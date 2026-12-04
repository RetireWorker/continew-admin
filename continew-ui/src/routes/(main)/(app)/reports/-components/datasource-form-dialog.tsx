import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { Database, PlugZap } from 'lucide-react'

import { PasswordInput } from '@/components/password-input'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import {
  createGoviewDatasource,
  GOVIEW_DB_TYPE_OPTIONS,
  GOVIEW_DB_TYPE_LABELS,
  GOVIEW_JDBC_DANGEROUS_PARAM_PATTERN,
  goviewKeys,
  runGoviewTestConnection,
  updateGoviewDatasource,
  type GoviewDatasourceReq,
  type GoviewDatasourceResp,
  type GoviewDbType
} from '@/lib/api/goview'
import { encryptByRsa } from '@/lib/crypto'

/** Mirrors `RegexConstants.GENERAL_CODE`, which the backend applies to 编码. */
const CODE_PATTERN = /^[a-zA-Z][a-zA-Z0-9_]{1,29}$/

/**
 * A create has to carry a password, but an edit leaves the field empty to mean "keep the stored one".
 * The object schema cannot express that, so the rule only sits on the field for a create.
 */
const createPasswordRule = z.string().min(1, '请输入密码')

/** Numeric fields stay strings so the inputs remain controlled and empty-able. */
const integerField = (label: string, min: number, max: number) =>
  z
    .string()
    .refine(
      value => /^\d+$/.test(value) && Number(value) >= min && Number(value) <= max,
      `${label}需为 ${min}-${max} 的整数`
    )

const formSchema = z
  .object({
    name: z.string().trim().min(1, '请输入数据源名称').max(100, '名称长度不能超过 100 个字符'),
    code: z.string().trim().regex(CODE_PATTERN, '编码长度为 2-30 个字符，支持大小写字母、数字、下划线，以字母开头'),
    dbType: z.enum(['MYSQL', 'POSTGRESQL', 'ORACLE', 'DM'], { message: '请选择库型' }),
    jdbcUrl: z.string().trim().max(500, 'JDBC 地址长度不能超过 500 个字符'),
    username: z.string().trim().min(1, '请输入账号').max(100, '账号长度不能超过 100 个字符'),
    password: z.string().max(200, '密码长度不能超过 200 个字符'),
    poolSize: integerField('连接池大小', 1, 32),
    queryTimeout: integerField('查询超时', 1, 600),
    status: z.number().int().min(1).max(2),
    remarks: z.string().trim().max(500, '备注长度不能超过 500 个字符')
  })
  .superRefine((values, ctx) => {
    // The prefix depends on 库型, which a per-field validator cannot read; the issue is routed to
    // jdbcUrl so it renders under that input, exactly as the storage form routes its OSS rules.
    const error = validateJdbcUrl(values.jdbcUrl.trim(), values.dbType)

    if (error) {
      ctx.addIssue({ code: z.ZodIssueCode.custom, path: ['jdbcUrl'], message: error })
    }
  })

type FormValues = z.infer<typeof formSchema>

/** The example address each db_type shows, using that type's own prefix. */
const URL_PLACEHOLDERS: Record<GoviewDbType, string> = {
  MYSQL: 'jdbc:mysql://10.0.0.12:3306/biz?useUnicode=true&characterEncoding=utf8',
  POSTGRESQL: 'jdbc:postgresql://10.0.0.12:5432/biz',
  ORACLE: 'jdbc:oracle:thin:@//10.0.0.12:1521/ORCLPDB1',
  DM: 'jdbc:dm://10.0.0.12:5236?schema=BIZ'
}

const EMPTY_FORM: FormValues = {
  name: '',
  code: '',
  dbType: 'MYSQL',
  jdbcUrl: '',
  username: '',
  password: '',
  poolSize: '5',
  queryTimeout: '30',
  status: 1,
  remarks: ''
}

/** The stored password is never returned, so the field starts empty and empty means "keep it". */
function toFormValues(datasource: GoviewDatasourceResp): FormValues {
  return {
    name: datasource.name ?? '',
    code: datasource.code ?? '',
    dbType: datasource.dbType ?? 'MYSQL',
    jdbcUrl: datasource.jdbcUrl ?? '',
    username: datasource.username ?? '',
    password: '',
    poolSize: String(datasource.poolSize ?? 5),
    queryTimeout: String(datasource.queryTimeout ?? 30),
    status: datasource.status ?? 1,
    remarks: datasource.remarks ?? ''
  }
}

/** The only accepted JDBC prefix for a db_type (plan §4.3); the server checks it again. */
export function jdbcUrlPrefixOf(dbType: GoviewDbType) {
  return GOVIEW_DB_TYPE_OPTIONS.find(option => option.value === dbType)?.urlPrefix ?? ''
}

/**
 * URL rules mirrored from the server so an obvious mistake is caught before a round trip.
 *
 * The network allowlist is not mirrored: it resolves the host to an IP, which a browser cannot do,
 * so the backend message stays the user-visible answer for that case.
 */
export function validateJdbcUrl(jdbcUrl: string, dbType: GoviewDbType): string | null {
  if (!jdbcUrl) {
    return '请输入 JDBC 地址'
  }

  const prefix = jdbcUrlPrefixOf(dbType)
  if (!jdbcUrl.toLowerCase().startsWith(prefix.toLowerCase())) {
    return `${GOVIEW_DB_TYPE_LABELS[dbType] ?? dbType} 的地址需以 ${prefix} 开头`
  }

  if (GOVIEW_JDBC_DANGEROUS_PARAM_PATTERN.test(jdbcUrl)) {
    return '地址包含危险的 JDBC 参数（本地文件读取或反序列化），请移除后重试'
  }

  return null
}

/** Identifies the connection-relevant fields, so a passed test can be shown as still current. */
function fingerprintOf(values: FormValues) {
  return [
    values.dbType,
    values.jdbcUrl.trim(),
    values.username.trim(),
    values.password,
    values.poolSize,
    values.queryTimeout
  ].join('|')
}

interface DatasourceFormDialogProps {
  /** The datasource being edited, or `null` to create one. The list row is the only source of it. */
  readonly datasource: GoviewDatasourceResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * Create and edit form for one external datasource, whose 测试连接 also works on an unsaved form
 * because the backend accepts the whole body rather than only a stored row.
 *
 * Save and test run through one validation path: `intentRef` tells `onSubmit` which call to make, so
 * the URL and password rules cannot drift between the two buttons.
 */
export function DatasourceFormDialog({ datasource, open, onClose }: DatasourceFormDialogProps) {
  const queryClient = useQueryClient()
  const formRef = React.useRef<HTMLFormElement>(null)
  const intentRef = React.useRef<'save' | 'test'>('save')
  const isCreate = datasource === null
  const [isTesting, setIsTesting] = React.useState(false)
  /** Fingerprint of the configuration whose test passed; any edit to it clears the marker. */
  const [testedFingerprint, setTestedFingerprint] = React.useState<string | null>(null)

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const intent = intentRef.current
      const password = value.password.trim()
      // The ref only carries the intent into this run; nothing downstream needs to read it again.
      intentRef.current = 'save'

      let body: GoviewDatasourceReq
      try {
        body = {
          name: value.name.trim(),
          code: value.code.trim(),
          dbType: value.dbType,
          jdbcUrl: value.jdbcUrl.trim(),
          username: value.username.trim(),
          // A blank password on an edit is left out so the stored one survives; it never travels in clear.
          ...(password ? { password: encryptByRsa(password) } : {}),
          poolSize: Number(value.poolSize),
          queryTimeout: Number(value.queryTimeout),
          status: value.status as GoviewDatasourceReq['status'],
          remarks: value.remarks.trim() || null
        }
      } catch {
        // Encryption runs locally, so the HTTP layer is not there to report it.
        toast.add({ title: '密码加密失败，请刷新页面后重试', type: 'error' })
        return
      }

      if (intent === 'test') {
        setIsTesting(true)

        try {
          await runGoviewTestConnection(datasource ? { ...body, datasourceId: datasource.id } : body, {
            onSuccess: () => {
              setTestedFingerprint(fingerprintOf(value))
              void queryClient.invalidateQueries({ queryKey: goviewKeys.datasourcesRoot() })
              toast.add({ title: '连接成功', type: 'success' })
            },
            onFailure: message => toast.add({ title: message, type: 'error' })
          })
        } finally {
          setIsTesting(false)
        }
        return
      }

      try {
        if (isCreate) {
          await createGoviewDatasource(body)
        } else {
          await updateGoviewDatasource(datasource.id, body)
        }
      } catch {
        // The HTTP layer already reported the failure (编码重复、网段越界…); keep the dialog open.
        return
      }

      onClose()
      void queryClient.invalidateQueries({ queryKey: goviewKeys.datasourcesRoot() })
      void queryClient.invalidateQueries({ queryKey: goviewKeys.datasetsRoot() })
      toast.add({ title: isCreate ? '新增数据源成功' : '修改数据源成功', type: 'success' })
    }
  })

  const submit = async (intent: 'save' | 'test') => {
    intentRef.current = intent
    // Run the object validator first: `handleSubmit` stops at field errors and would hide the
    // form-level rules (the JDBC prefix, which also depends on 库型).
    await form.validate('submit')
    await form.handleSubmit()

    requestAnimationFrame(() => {
      formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
    })
  }

  useFillFormOnce({
    open,
    isEdit: !isCreate,
    entityKey: datasource?.id,
    record: datasource ?? undefined,
    buildValues: ({ isEdit: editing, record }) => (editing && record ? toFormValues(record) : { ...EMPTY_FORM }),
    apply: values => form.reset(values, { keepDefaultValues: true }),
    onFilled: () => {
      setTestedFingerprint(null)
      setIsTesting(false)
      intentRef.current = 'save'
    }
  })

  // `form.state` is a render-time snapshot, so the values that drive the placeholder, the "已验证"
  // marker and the busy flag come from subscriptions.
  const values = useSelector(form.store, state => state.values)
  const isSubmitting = useSelector(form.store, state => state.isSubmitting)
  const tested = testedFingerprint !== null && testedFingerprint === fingerprintOf(values)
  const isBusy = isSubmitting || isTesting

  return (
    <Dialog
      open={open}
      onOpenChange={nextOpen => {
        // Closing mid-request would leave the test or save in flight with no way to report it.
        if (!nextOpen && !isBusy) {
          onClose()
        }
      }}
    >
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Database className="size-4" />
            {isCreate ? '新增数据源' : '修改数据源'}
          </DialogTitle>
          <DialogDescription>数据集通过数据源访问外部数据库；密码加密存储且永不回显</DialogDescription>
        </DialogHeader>

        <form
          ref={formRef}
          noValidate
          onSubmit={event => {
            event.preventDefault()
            void submit('save')
          }}
        >
          <div className="max-h-[60vh] min-h-0 overflow-y-auto overscroll-contain px-1">
            <FieldGroup className="gap-4">
              <div className="grid gap-4 sm:grid-cols-2">
                <form.Field name="name" validators={{ onDynamic: formSchema.shape.name }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel htmlFor="datasource-name">
                          名称
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          id="datasource-name"
                          name="name"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          maxLength={100}
                          placeholder="请输入数据源名称"
                          disabled={isBusy}
                          aria-invalid={invalid}
                        />
                        <FieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>

                <form.Field name="code" validators={{ onDynamic: formSchema.shape.code }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel htmlFor="datasource-code">
                          编码
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          id="datasource-code"
                          name="code"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          maxLength={30}
                          placeholder="例如：biz_mysql"
                          className="font-mono text-xs"
                          disabled={isBusy}
                          aria-invalid={invalid}
                        />
                        <FieldDescription>数据集与运行时装载按编码引用</FieldDescription>
                        <FieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              </div>

              <div className="grid gap-4 sm:grid-cols-2">
                <form.Field name="dbType" validators={{ onDynamic: formSchema.shape.dbType }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel>
                          库型
                          <RequiredMark />
                        </FieldLabel>
                        <Select
                          items={GOVIEW_DB_TYPE_OPTIONS}
                          value={field.state.value}
                          onValueChange={value => field.handleChange((value ?? 'MYSQL') as FormValues['dbType'])}
                        >
                          <SelectTrigger className="w-full" aria-invalid={invalid}>
                            <SelectValue placeholder="请选择库型" />
                          </SelectTrigger>
                          <SelectContent alignItemWithTrigger={false}>
                            <SelectGroup>
                              {GOVIEW_DB_TYPE_OPTIONS.map(option => (
                                <SelectItem key={option.value} value={option.value}>
                                  {option.label}
                                </SelectItem>
                              ))}
                            </SelectGroup>
                          </SelectContent>
                        </Select>
                        <FieldDescription>
                          驱动由服务端固定，地址需以 {jdbcUrlPrefixOf(field.state.value)} 开头
                        </FieldDescription>
                        <FieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>

                <form.Field name="username" validators={{ onDynamic: formSchema.shape.username }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel htmlFor="datasource-username">
                          账号
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          id="datasource-username"
                          name="username"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          maxLength={100}
                          autoComplete="off"
                          placeholder="建议使用只读账号"
                          disabled={isBusy}
                          aria-invalid={invalid}
                        />
                        <FieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              </div>

              <form.Field name="jdbcUrl" validators={{ onDynamic: formSchema.shape.jdbcUrl }}>
                {field => {
                  // The prefix rule reads 库型 as well, so it lives on the object schema and arrives here
                  // as an issue whose path is jdbcUrl (same channel as the storage form's OSS rules).
                  const errors = field.state.meta.errors
                  const invalid = errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel htmlFor="datasource-jdbc-url">
                        JDBC 地址
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        id="datasource-jdbc-url"
                        name="jdbcUrl"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        maxLength={500}
                        placeholder={URL_PLACEHOLDERS[values.dbType]}
                        className="font-mono text-xs"
                        disabled={isBusy}
                        aria-invalid={invalid}
                      />
                      <FieldDescription>仅允许内网白名单网段，保存与执行前都会复核解析结果</FieldDescription>
                      <FieldError errors={errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="password" validators={isCreate ? { onDynamic: createPasswordRule } : undefined}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel htmlFor="datasource-password">
                        密码
                        {isCreate ? <RequiredMark /> : null}
                      </FieldLabel>
                      <PasswordInput
                        id="datasource-password"
                        name="datasource-password"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        maxLength={200}
                        autoComplete="new-password"
                        placeholder={isCreate ? '请输入密码' : '留空表示不修改'}
                        disabled={isBusy}
                        aria-invalid={invalid}
                      />
                      <FieldDescription>
                        {isCreate
                          ? '密码经 RSA 加密上送，服务端解密后再字段加密落库'
                          : '已存储的密码不回显；留空即保持不变，填写则覆盖原值'}
                      </FieldDescription>
                      <FieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <div className="grid gap-4 sm:grid-cols-2">
                <form.Field name="poolSize" validators={{ onDynamic: formSchema.shape.poolSize }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel htmlFor="datasource-pool-size">连接池大小</FieldLabel>
                        <Input
                          id="datasource-pool-size"
                          name="poolSize"
                          type="number"
                          min={1}
                          max={32}
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          placeholder="默认 5"
                          disabled={isBusy}
                          aria-invalid={invalid}
                        />
                        <FieldDescription>该数据源同时打开的最大连接数</FieldDescription>
                        <FieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>

                <form.Field name="queryTimeout" validators={{ onDynamic: formSchema.shape.queryTimeout }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel htmlFor="datasource-query-timeout">查询超时（秒）</FieldLabel>
                        <Input
                          id="datasource-query-timeout"
                          name="queryTimeout"
                          type="number"
                          min={1}
                          max={600}
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          placeholder="默认 30"
                          disabled={isBusy}
                          aria-invalid={invalid}
                        />
                        <FieldDescription>单次查询超过该时长即中断</FieldDescription>
                        <FieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              </div>

              <form.Field name="remarks" validators={{ onDynamic: formSchema.shape.remarks }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel htmlFor="datasource-remarks">备注</FieldLabel>
                      <Textarea
                        id="datasource-remarks"
                        name="remarks"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        maxLength={500}
                        rows={2}
                        placeholder="请输入备注（选填）"
                        disabled={isBusy}
                        aria-invalid={invalid}
                      />
                      <FieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="status">
                {field => (
                  <Field orientation="horizontal">
                    <div className="flex flex-col gap-1">
                      <FieldLabel htmlFor="datasource-status">状态</FieldLabel>
                      <FieldDescription>
                        {field.state.value === 1 ? '启用后数据集可正常取数' : '停用后运行时取数将被拒绝'}
                      </FieldDescription>
                    </div>
                    <Switch
                      id="datasource-status"
                      checked={field.state.value === 1}
                      disabled={isBusy}
                      onCheckedChange={checked => field.handleChange(checked ? 1 : 2)}
                    />
                  </Field>
                )}
              </form.Field>
            </FieldGroup>
          </div>

          <DialogFooter>
            <Button type="button" variant="outline" disabled={isBusy} onClick={() => void submit('test')}>
              {isTesting ? <Spinner /> : <PlugZap />}
              {isTesting ? '测试中' : tested ? '重新测试' : '测试连接'}
            </Button>
            <Button type="button" variant="outline" disabled={isBusy} onClick={onClose}>
              取消
            </Button>
            <Button type="submit" disabled={isBusy}>
              {isSubmitting ? (
                <>
                  <Spinner />
                  保存中
                </>
              ) : (
                '保存'
              )}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
