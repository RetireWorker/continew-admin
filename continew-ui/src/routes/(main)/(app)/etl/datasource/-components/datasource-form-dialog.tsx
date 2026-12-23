import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { Database } from 'lucide-react'

import { RequiredMark } from '@/components/required-mark'
import { Alert, AlertDescription } from '@/components/ui/alert'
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
import {
  createEtlDatasource,
  ETL_JDBC_DB_TYPES,
  etlKeys,
  getEtlDatasource,
  queryConnectorTypes,
  updateEtlDatasource,
  type DisEnableStatus,
  type EtlDataSourceReq,
  type EtlDbType,
  type NonJdbcExtField
} from '@/lib/api/etl'
import { encryptByRsa } from '@/lib/crypto'

/** 表单里的连接器类型选项；非 JDBC 项标注「非 JDBC」以与源表单文案一致。 */
const DB_TYPE_ITEMS: ReadonlyArray<{ value: EtlDbType; label: string }> = [
  { value: 'oracle', label: 'Oracle' },
  { value: 'dameng', label: '达梦' },
  { value: 'mysql', label: 'MySQL' },
  { value: 'postgresql', label: 'PostgreSQL' },
  { value: 'sqlserver', label: 'SQLServer' },
  { value: 'kingbase', label: '人大金仓' },
  { value: 'opengauss', label: '华为高斯' },
  { value: 'kafka', label: 'Kafka（非 JDBC）' },
  { value: 'elasticsearch', label: 'Elasticsearch（非 JDBC）' },
  { value: 'file', label: '文件（非 JDBC）' },
  { value: 'http', label: 'HTTP（非 JDBC）' },
  { value: 'rabbitmq', label: 'RabbitMQ（非 JDBC）' }
]

interface DbProfile {
  readonly defaultPort: number
  readonly driver: string
  /** 生成 JDBC URL；Oracle 额外区分 SID/服务名。 */
  readonly buildUrl: (host: string, port: number, db: string, oracleMode?: 'SID' | 'SERVICE') => string
}

const DB_PROFILES: Partial<Record<EtlDbType, DbProfile>> = {
  mysql: {
    defaultPort: 3306,
    driver: 'com.mysql.cj.jdbc.Driver',
    buildUrl: (h, p, db) =>
      `jdbc:mysql://${h}:${p}/${db}?useUnicode=true&characterEncoding=UTF-8&useSSL=false&allowPublicKeyRetrieval=true`
  },
  postgresql: {
    defaultPort: 5432,
    driver: 'org.postgresql.Driver',
    buildUrl: (h, p, db) => `jdbc:postgresql://${h}:${p}/${db}`
  },
  oracle: {
    defaultPort: 1521,
    driver: 'oracle.jdbc.OracleDriver',
    buildUrl: (h, p, db, mode) =>
      mode === 'SERVICE' ? `jdbc:oracle:thin:@//${h}:${p}/${db}` : `jdbc:oracle:thin:@${h}:${p}:${db}`
  },
  dameng: {
    defaultPort: 5236,
    driver: 'dm.jdbc.driver.DmDriver',
    buildUrl: (h, p, db) => `jdbc:dm://${h}:${p}/${db}`
  },
  sqlserver: {
    defaultPort: 1433,
    driver: 'com.microsoft.sqlserver.jdbc.SQLServerDriver',
    buildUrl: (h, p, db) => `jdbc:sqlserver://${h}:${p};databaseName=${db}`
  },
  kingbase: {
    defaultPort: 54321,
    driver: 'com.kingbase8.Driver',
    buildUrl: (h, p, db) => `jdbc:kingbase8://${h}:${p}/${db}`
  },
  opengauss: {
    defaultPort: 5432,
    driver: 'org.opengauss.Driver',
    buildUrl: (h, p, db) => `jdbc:opengauss://${h}:${p}/${db}`
  }
}

/** 查询 `/etl/connector/types` 失败时使用的本地兜底扩展字段定义。 */
const FALLBACK_EXT_FIELDS: Record<string, NonJdbcExtField[]> = {
  kafka: [
    { key: 'brokers', label: 'Kafka 集群地址', required: true, placeholder: '127.0.0.1:9092' },
    { key: 'topic', label: 'Topic（默认主题）', required: false, placeholder: 'my-topic' },
    { key: 'consumerGroup', label: '消费者组', required: false, placeholder: 'continew-etl' }
  ],
  elasticsearch: [
    { key: 'hosts', label: 'ES 地址', required: true, placeholder: 'http://127.0.0.1:9200' },
    { key: 'username', label: '用户名', required: false },
    { key: 'password', label: '密码', required: false, type: 'password' }
  ],
  file: [
    { key: 'path', label: '文件路径', required: true, placeholder: '/data/etl/input' },
    { key: 'format', label: '文件格式', required: false, placeholder: 'csv 或 json' }
  ],
  http: [
    { key: 'url', label: '请求地址', required: true, placeholder: 'http://api.example.com/data' },
    { key: 'method', label: '请求方法', required: false, placeholder: 'GET' }
  ],
  rabbitmq: [
    { key: 'host', label: 'RabbitMQ 主机', required: true, placeholder: '127.0.0.1' },
    { key: 'port', label: '端口', required: false, placeholder: '5672' },
    { key: 'username', label: '用户名', required: false, placeholder: 'guest' },
    { key: 'password', label: '密码', required: false, type: 'password' },
    { key: 'queue', label: '队列名', required: true, placeholder: 'etl-queue' },
    { key: 'virtualHost', label: 'Virtual Host', required: false, placeholder: '/' }
  ]
}

function isJdbc(dbType: EtlDbType): boolean {
  return (ETL_JDBC_DB_TYPES as readonly string[]).includes(dbType)
}

/** 密码类扩展字段判定：元数据 `type`/`sensitive` 优先，否则按键名兜底。 */
function isPasswordField(field: Pick<NonJdbcExtField, 'key' | 'type' | 'sensitive'>): boolean {
  if (field.sensitive === true) return true
  if (typeof field.type === 'string' && field.type.toLowerCase() === 'password') return true
  return /password|pwd|passwd/i.test(field.key)
}

interface DatasourceFormState {
  name: string
  code: string
  dbType: EtlDbType
  host: string
  port: string
  databaseName: string
  schemaName: string
  jdbcUrl: string
  username: string
  password: string
  driverClassName: string
  extConfigJson: string
  status: DisEnableStatus
  remark: string
  oracleMode: 'SID' | 'SERVICE'
  /** 非 JDBC 动态扩展字段，键为字段 key。 */
  extFields: Record<string, string>
}

function emptyForm(dbType: EtlDbType = 'mysql'): DatasourceFormState {
  const profile = DB_PROFILES[dbType]
  return {
    name: '',
    code: '',
    dbType,
    host: '',
    port: String(profile?.defaultPort ?? ''),
    databaseName: '',
    schemaName: '',
    jdbcUrl: profile ? profile.buildUrl('localhost', profile.defaultPort, '', 'SID') : '',
    username: '',
    password: '',
    driverClassName: profile?.driver ?? '',
    extConfigJson: '',
    status: 1,
    remark: '',
    oracleMode: 'SID',
    extFields: {}
  }
}

type FormErrors = Partial<
  Record<'name' | 'code' | 'host' | 'port' | 'databaseName' | 'jdbcUrl' | 'username' | 'ext', string>
>

interface EtlDatasourceFormDialogProps {
  /** 修改的数据源 ID；`null` 表示新增。 */
  readonly datasourceId: string | null
  readonly open: boolean
  readonly onClose: () => void
  /** 传入被复制数据源的 ID 时，表单以该数据为模板打开（新增语义）。 */
  readonly copyFromId?: string | null
}

/** 新增/修改数据源；JDBC 库自动生成 URL 与驱动，密码 RSA 加密后提交。 */
export function EtlDatasourceFormDialog({ datasourceId, open, onClose, copyFromId }: EtlDatasourceFormDialogProps) {
  const isEdit = datasourceId !== null
  const sourceId = isEdit ? datasourceId : (copyFromId ?? null)
  const queryClient = useQueryClient()
  const [form, setForm] = React.useState<DatasourceFormState>(emptyForm)
  const [errors, setErrors] = React.useState<FormErrors>({})

  const detail = useQuery({
    queryKey: etlKeys.datasourceDetail(sourceId),
    queryFn: () => getEtlDatasource(sourceId as string),
    enabled: open && sourceId !== null
  })

  const connectorTypes = useQuery({
    queryKey: etlKeys.connectorTypes(),
    queryFn: () => queryConnectorTypes(),
    enabled: open,
    staleTime: 5 * 60_000
  })

  const extFieldMeta = React.useMemo<Record<string, NonJdbcExtField[]>>(() => {
    const remote = connectorTypes.data?.nonJdbcExtFields
    if (remote && Object.keys(remote).length > 0) return remote
    return FALLBACK_EXT_FIELDS
  }, [connectorTypes.data])

  const currentExtFields = React.useMemo<NonJdbcExtField[]>(
    () => (isJdbc(form.dbType) ? [] : (extFieldMeta[form.dbType] ?? [])),
    [extFieldMeta, form.dbType]
  )

  React.useEffect(() => {
    if (!open) {
      setForm(emptyForm())
      setErrors({})
    }
  }, [open])

  React.useEffect(() => {
    if (!open || !detail.data) return
    const data = detail.data
    const next = emptyForm(data.dbType)
    const extFields: Record<string, string> = {}
    if (!isJdbc(data.dbType) && data.extConfigJson) {
      const metaByKey = new Map((extFieldMeta[data.dbType] ?? []).map(field => [field.key, field]))
      try {
        const parsed = JSON.parse(data.extConfigJson) as Record<string, unknown>
        for (const [key, value] of Object.entries(parsed)) {
          const field = metaByKey.get(key) ?? { key }
          // 密码类字段后端返回掩码，编辑态留空表示不修改。
          if (isPasswordField(field)) {
            extFields[key] = ''
            continue
          }
          extFields[key] = Array.isArray(value) ? value.join(',') : String(value ?? '')
        }
      } catch {
        // 扩展配置非法 JSON 时忽略，用户可在动态字段中重新填写。
      }
    }
    setForm({
      ...next,
      name: data.name,
      code: data.code,
      dbType: data.dbType,
      host: data.host ?? '',
      port: data.port ? String(data.port) : String(next.port),
      databaseName: data.databaseName ?? '',
      schemaName: data.schemaName ?? '',
      jdbcUrl: data.jdbcUrl ?? '',
      username: data.username ?? '',
      password: '',
      driverClassName: data.driverClassName ?? next.driverClassName,
      extConfigJson: isJdbc(data.dbType) ? (data.extConfigJson ?? '') : '',
      status: data.status,
      remark: data.remark ?? '',
      oracleMode: data.jdbcUrl?.includes('@//') ? 'SERVICE' : 'SID',
      extFields
    })
    setErrors({})
  }, [detail.data, extFieldMeta, open])

  const jdbc = isJdbc(form.dbType)

  const regenerateUrl = React.useCallback((state: DatasourceFormState, dbType: EtlDbType): string => {
    const profile = DB_PROFILES[dbType]
    if (!profile) return state.jdbcUrl
    const port = Number(state.port) || profile.defaultPort
    return profile.buildUrl(state.host || 'localhost', port, state.databaseName || '', state.oracleMode)
  }, [])

  const changeDbType = (dbType: EtlDbType) => {
    setForm(current => {
      const profile = DB_PROFILES[dbType]
      const next: DatasourceFormState = {
        ...current,
        dbType,
        port: profile ? String(profile.defaultPort) : current.port,
        driverClassName: profile?.driver ?? '',
        oracleMode: 'SID',
        extFields: {}
      }
      next.jdbcUrl = regenerateUrl(next, dbType)
      return next
    })
  }

  const updateConnectionField = (field: 'host' | 'port' | 'databaseName', value: string) => {
    setForm(current => {
      const next = { ...current, [field]: value }
      next.jdbcUrl = regenerateUrl(next, current.dbType)
      return next
    })
  }

  const updateOracleMode = (mode: 'SID' | 'SERVICE') => {
    setForm(current => {
      const next = { ...current, oracleMode: mode }
      next.jdbcUrl = regenerateUrl(next, current.dbType)
      return next
    })
  }

  const mutation = useMutation({
    mutationFn: async (state: DatasourceFormState) => {
      const encryptedPassword = state.password.trim() ? encryptByRsa(state.password) : ''
      const body: EtlDataSourceReq = {
        name: state.name.trim(),
        code: state.code.trim(),
        dbType: state.dbType,
        status: state.status,
        remark: state.remark.trim() || undefined
      }
      if (jdbc) {
        body.host = state.host.trim()
        body.port = Number(state.port)
        body.databaseName = state.databaseName.trim()
        body.schemaName = state.schemaName.trim() || undefined
        body.jdbcUrl = state.jdbcUrl.trim()
        body.username = state.username.trim()
        body.password = encryptedPassword
        body.driverClassName = state.driverClassName.trim() || undefined
        body.extConfigJson = state.extConfigJson.trim()
          ? encryptJsonPasswords(state.extConfigJson)
          : state.extConfigJson
      } else {
        // 非 JDBC：JDBC 专属字段留空，扩展配置抽取为 JSON，密码类字段 RSA 加密。
        const extConfig: Record<string, string> = {}
        for (const field of currentExtFields) {
          const value = state.extFields[field.key]
          if (value !== undefined && value.trim() !== '') {
            extConfig[field.key] = isPasswordField(field) ? encryptByRsa(value) : value
          }
        }
        body.host = ''
        body.port = 0
        body.databaseName = ''
        body.jdbcUrl = ''
        body.username = ''
        body.password = encryptedPassword
        body.extConfigJson = JSON.stringify(extConfig)
      }
      if (isEdit) {
        await updateEtlDatasource(datasourceId, body)
        return
      }
      await createEtlDatasource(body)
    },
    onSuccess: () => {
      onClose()
      void queryClient.invalidateQueries({ queryKey: etlKeys.datasourceLists() })
      void queryClient.invalidateQueries({ queryKey: etlKeys.datasourceOptions() })
      toast.add({ title: isEdit ? '修改成功' : '新增成功', type: 'success' })
    }
  })

  const validate = (state: DatasourceFormState): FormErrors => {
    const next: FormErrors = {}
    if (!state.name.trim()) next.name = '请输入数据源名称'
    if (!state.code.trim()) next.code = '请输入数据源编码'
    if (jdbc) {
      if (!state.host.trim()) next.host = '请输入主机地址'
      const port = Number(state.port)
      if (!state.port.trim() || !Number.isInteger(port) || port < 1 || port > 65535) next.port = '端口需为 1-65535'
      if (!state.databaseName.trim()) next.databaseName = '请输入数据库名'
      if (!state.jdbcUrl.trim()) next.jdbcUrl = '请输入 JDBC URL'
      if (!state.username.trim()) next.username = '请输入用户名'
    } else {
      const missing = currentExtFields.filter(field => {
        if (isPasswordField(field) && isEdit) return false
        return field.required && !state.extFields[field.key]?.trim()
      })
      if (missing.length > 0) next.ext = `${missing.map(field => field.label).join('、')}为必填项`
    }
    return next
  }

  const handleSubmit = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const next = validate(form)
    setErrors(next)
    if (Object.keys(next).length > 0) return
    mutation.mutate(form)
  }

  return (
    <Dialog open={open} onOpenChange={next => (!next && !mutation.isPending ? onClose() : undefined)}>
      <DialogContent className="flex max-h-[calc(100dvh-2rem)] flex-col sm:max-w-2xl">
        <DialogHeader className="shrink-0">
          <DialogTitle className="flex items-center gap-2">
            <Database className="size-4" />
            {isEdit ? '修改数据源' : '新增数据源'}
          </DialogTitle>
          <DialogDescription>
            {isEdit ? '编辑时密码与密码类扩展字段留空表示不修改原值。' : '密码在提交前经 RSA 加密，服务端解密后保存。'}
          </DialogDescription>
        </DialogHeader>

        {!jdbc ? (
          <Alert className="shrink-0">
            <AlertDescription>
              非 JDBC 连接器（Kafka / Elasticsearch / 文件 / HTTP / RabbitMQ）的连接信息保存在扩展配置中，
              任务发布时由平台自动填充到 SeaTunnel 配置的对应占位符。
            </AlertDescription>
          </Alert>
        ) : null}

        <form onSubmit={handleSubmit} noValidate className="flex min-h-0 flex-1 flex-col gap-4">
          <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain px-1">
            <FieldGroup>
              <div className="grid gap-4 sm:grid-cols-2">
                <Field data-invalid={Boolean(errors.name)}>
                  <FieldLabel htmlFor="etl-ds-name">
                    数据源名称
                    <RequiredMark />
                  </FieldLabel>
                  <Input
                    id="etl-ds-name"
                    value={form.name}
                    maxLength={100}
                    onChange={event => setForm(current => ({ ...current, name: event.target.value }))}
                  />
                  {errors.name ? <FieldError>{errors.name}</FieldError> : null}
                </Field>
                <Field data-invalid={Boolean(errors.code)}>
                  <FieldLabel htmlFor="etl-ds-code">
                    数据源编码
                    <RequiredMark />
                  </FieldLabel>
                  <Input
                    id="etl-ds-code"
                    value={form.code}
                    maxLength={64}
                    className="font-mono"
                    onChange={event => setForm(current => ({ ...current, code: event.target.value }))}
                  />
                  {errors.code ? <FieldError>{errors.code}</FieldError> : null}
                </Field>
              </div>

              <Field>
                <FieldLabel htmlFor="etl-ds-dbtype">{jdbc ? '数据库类型' : '连接器类型'}</FieldLabel>
                <Select
                  items={DB_TYPE_ITEMS}
                  value={form.dbType}
                  onValueChange={value => changeDbType(value as EtlDbType)}
                >
                  <SelectTrigger id="etl-ds-dbtype" className="w-full">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectGroup>
                      {DB_TYPE_ITEMS.map(item => (
                        <SelectItem key={item.value} value={item.value}>
                          {item.label}
                        </SelectItem>
                      ))}
                    </SelectGroup>
                  </SelectContent>
                </Select>
              </Field>

              {jdbc ? (
                <JdbcFields
                  form={form}
                  errors={errors}
                  onField={updateConnectionField}
                  onOracleMode={updateOracleMode}
                  onPatch={patch => setForm(current => ({ ...current, ...patch }))}
                />
              ) : (
                <ExtFields
                  fields={currentExtFields}
                  values={form.extFields}
                  isEdit={isEdit}
                  error={errors.ext}
                  onChange={(key, value) =>
                    setForm(current => ({ ...current, extFields: { ...current.extFields, [key]: value } }))
                  }
                />
              )}

              <div className="grid gap-4 sm:grid-cols-2">
                <Field>
                  <FieldLabel htmlFor="etl-ds-status">状态</FieldLabel>
                  <div className="flex h-8 items-center gap-2">
                    <Switch
                      id="etl-ds-status"
                      checked={form.status === 1}
                      onCheckedChange={checked => setForm(current => ({ ...current, status: checked ? 1 : 2 }))}
                    />
                    <span className="text-sm text-muted-foreground">{form.status === 1 ? '启用' : '禁用'}</span>
                  </div>
                </Field>
              </div>

              <Field>
                <FieldLabel htmlFor="etl-ds-remark">备注</FieldLabel>
                <Textarea
                  id="etl-ds-remark"
                  value={form.remark}
                  maxLength={255}
                  rows={3}
                  className="resize-none"
                  onChange={event => setForm(current => ({ ...current, remark: event.target.value }))}
                />
              </Field>
            </FieldGroup>
          </div>

          <DialogFooter className="mt-4 shrink-0">
            <Button type="button" variant="outline" onClick={onClose} disabled={mutation.isPending}>
              取消
            </Button>
            <Button type="submit" disabled={mutation.isPending || (sourceId !== null && detail.isPending)}>
              {mutation.isPending ? <Spinner /> : null}
              {isEdit ? '保存' : '新增'}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}

interface JdbcFieldsProps {
  readonly form: DatasourceFormState
  readonly errors: FormErrors
  readonly onField: (field: 'host' | 'port' | 'databaseName', value: string) => void
  readonly onOracleMode: (mode: 'SID' | 'SERVICE') => void
  readonly onPatch: (patch: Partial<DatasourceFormState>) => void
}

function JdbcFields({ form, errors, onField, onOracleMode, onPatch }: JdbcFieldsProps) {
  return (
    <>
      {form.dbType === 'oracle' ? (
        <Field>
          <FieldLabel>Oracle 连接方式</FieldLabel>
          <div className="flex h-8 items-center gap-4 text-sm">
            <label className="flex items-center gap-2">
              <input
                type="radio"
                name="etl-oracle-mode"
                checked={form.oracleMode === 'SID'}
                onChange={() => onOracleMode('SID')}
              />
              SID
            </label>
            <label className="flex items-center gap-2">
              <input
                type="radio"
                name="etl-oracle-mode"
                checked={form.oracleMode === 'SERVICE'}
                onChange={() => onOracleMode('SERVICE')}
              />
              服务名
            </label>
          </div>
        </Field>
      ) : null}

      <div className="grid gap-4 sm:grid-cols-2">
        <Field data-invalid={Boolean(errors.host)}>
          <FieldLabel htmlFor="etl-ds-host">
            主机地址
            <RequiredMark />
          </FieldLabel>
          <Input
            id="etl-ds-host"
            value={form.host}
            maxLength={200}
            placeholder="localhost"
            onChange={event => onField('host', event.target.value)}
          />
          {errors.host ? <FieldError>{errors.host}</FieldError> : null}
        </Field>
        <Field data-invalid={Boolean(errors.port)}>
          <FieldLabel htmlFor="etl-ds-port">
            端口
            <RequiredMark />
          </FieldLabel>
          <Input
            id="etl-ds-port"
            inputMode="numeric"
            value={form.port}
            onChange={event => onField('port', event.target.value.replace(/[^\d]/g, ''))}
          />
          {errors.port ? <FieldError>{errors.port}</FieldError> : null}
        </Field>
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <Field data-invalid={Boolean(errors.databaseName)}>
          <FieldLabel htmlFor="etl-ds-db">
            {form.dbType === 'oracle' ? (form.oracleMode === 'SERVICE' ? '服务名' : 'SID') : '数据库名'}
            <RequiredMark />
          </FieldLabel>
          <Input
            id="etl-ds-db"
            value={form.databaseName}
            maxLength={100}
            onChange={event => onField('databaseName', event.target.value)}
          />
          {errors.databaseName ? <FieldError>{errors.databaseName}</FieldError> : null}
        </Field>
        <Field>
          <FieldLabel htmlFor="etl-ds-schema">Schema</FieldLabel>
          <Input
            id="etl-ds-schema"
            value={form.schemaName}
            maxLength={100}
            onChange={event => onPatch({ schemaName: event.target.value })}
          />
        </Field>
      </div>

      <Field data-invalid={Boolean(errors.jdbcUrl)}>
        <FieldLabel htmlFor="etl-ds-url">
          JDBC URL
          <RequiredMark />
        </FieldLabel>
        <Input
          id="etl-ds-url"
          value={form.jdbcUrl}
          maxLength={500}
          className="font-mono text-xs"
          onChange={event => onPatch({ jdbcUrl: event.target.value })}
        />
        <FieldDescription>根据数据库类型/主机/端口/库名自动生成，可手动修改。</FieldDescription>
        {errors.jdbcUrl ? <FieldError>{errors.jdbcUrl}</FieldError> : null}
      </Field>

      <div className="grid gap-4 sm:grid-cols-2">
        <Field data-invalid={Boolean(errors.username)}>
          <FieldLabel htmlFor="etl-ds-user">
            用户名
            <RequiredMark />
          </FieldLabel>
          <Input
            id="etl-ds-user"
            value={form.username}
            maxLength={100}
            onChange={event => onPatch({ username: event.target.value })}
          />
          {errors.username ? <FieldError>{errors.username}</FieldError> : null}
        </Field>
        <Field>
          <FieldLabel htmlFor="etl-ds-pwd">密码</FieldLabel>
          <Input
            id="etl-ds-pwd"
            type="password"
            value={form.password}
            maxLength={200}
            autoComplete="new-password"
            placeholder="编辑时留空表示不修改"
            onChange={event => onPatch({ password: event.target.value })}
          />
        </Field>
      </div>

      <Field>
        <FieldLabel htmlFor="etl-ds-driver">驱动类名</FieldLabel>
        <Input id="etl-ds-driver" value={form.driverClassName} readOnly className="font-mono text-xs" />
      </Field>

      <Field>
        <FieldLabel htmlFor="etl-ds-ext">扩展配置（JSON，可选）</FieldLabel>
        <Textarea
          id="etl-ds-ext"
          value={form.extConfigJson}
          rows={3}
          className="font-mono text-xs"
          placeholder="JSON 格式的扩展参数"
          onChange={event => onPatch({ extConfigJson: event.target.value })}
        />
      </Field>
    </>
  )
}

interface ExtFieldsProps {
  readonly fields: readonly NonJdbcExtField[]
  readonly values: Record<string, string>
  readonly isEdit: boolean
  readonly error?: string
  readonly onChange: (key: string, value: string) => void
}

function ExtFields({ fields, values, isEdit, error, onChange }: ExtFieldsProps) {
  if (fields.length === 0) return null
  return (
    <>
      {fields.map(field => {
        const passwordField = isPasswordField(field)
        return (
          <Field key={field.key}>
            <FieldLabel htmlFor={`etl-ds-ext-${field.key}`}>
              {field.label}
              {field.required && !(passwordField && isEdit) ? <RequiredMark /> : null}
            </FieldLabel>
            <Input
              id={`etl-ds-ext-${field.key}`}
              type={passwordField ? 'password' : 'text'}
              value={values[field.key] ?? ''}
              maxLength={500}
              autoComplete="off"
              placeholder={passwordField && isEdit ? '留空表示不修改' : (field.placeholder ?? `请输入 ${field.key}`)}
              onChange={event => onChange(field.key, event.target.value)}
            />
          </Field>
        )
      })}
      {error ? <FieldError>{error}</FieldError> : null}
    </>
  )
}

/** 递归加密手填 JSON 中的密码类字段；非法 JSON 原样返回交给后端校验。 */
function encryptJsonPasswords(text: string): string {
  try {
    const encrypt = (value: unknown): unknown => {
      if (Array.isArray(value)) return value.map(encrypt)
      if (value === null || typeof value !== 'object') return value
      return Object.fromEntries(
        Object.entries(value as Record<string, unknown>).map(([key, item]) => {
          if (isPasswordField({ key }) && typeof item === 'string' && item.trim() !== '') {
            return [key, encryptByRsa(item)]
          }
          return [key, encrypt(item)]
        })
      )
    }
    return JSON.stringify(encrypt(JSON.parse(text)))
  } catch {
    return text
  }
}
