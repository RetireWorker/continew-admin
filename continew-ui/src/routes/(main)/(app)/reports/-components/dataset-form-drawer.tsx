import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { Database, Plus, Table2, Trash2 } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Empty, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty'
import { Field, FieldDescription, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import {
  createGoviewDataset,
  extractGoviewSqlPlaceholders,
  GOVIEW_PARAM_TYPE_OPTIONS,
  goviewKeys,
  DATASOURCE_OPTION_PAGE_SIZE,
  listGoviewDatasourceOptions,
  toGoviewDatasetParams,
  updateGoviewDataset,
  type GoviewDatasetParam,
  type GoviewDatasetParamType,
  type GoviewDatasetReq,
  type GoviewDatasetResp
} from '@/lib/api/goview'

import { DatasetPreviewPanel } from './dataset-preview-panel'
import { GoviewCategoryTreeSelect } from './goview-category-tree-select'

/** Mirrors `GoviewDatasetReq` on the backend: lowercase letters, digits, dash and underscore. */
const CODE_PATTERN = /^[a-z][a-z0-9_-]*$/

/** Mirrors `GoviewDatasetParamReq`: a letter first, then letters, digits or underscores. */
const PARAM_NAME_PATTERN = /^[A-Za-z][A-Za-z0-9_]*$/

/** `${}` interpolation is rejected outright (plan §5.3); the server rejects it too. */
const INTERPOLATION_PATTERN = /\$\{|\$\(/

const integerField = (label: string, min: number, max: number) =>
  z
    .string()
    .refine(
      value => /^\d+$/.test(value) && Number(value) >= min && Number(value) <= max,
      `${label}需为 ${min}-${max} 的整数`
    )

const formSchema = z.object({
  datasourceId: z.string().min(1, '请选择数据源'),
  name: z.string().trim().min(1, '请输入数据集名称').max(100, '名称长度不能超过 100 个字符'),
  code: z.string().trim().regex(CODE_PATTERN, '编码需以小写字母开头，仅含小写字母、数字、中划线和下划线'),
  sqlText: z
    .string()
    .min(1, '请输入查询 SQL')
    .max(20000, 'SQL 长度不能超过 20000 个字符')
    .refine(value => !INTERPOLATION_PATTERN.test(value), '不支持 ${} 拼接，请使用 :name 命名参数'),
  maxRows: integerField('行数上限', 1, 10000),
  cacheSeconds: integerField('缓存秒数', 0, 86400),
  status: z.number().int().min(1).max(2),
  remarks: z.string().trim().max(500, '备注长度不能超过 500 个字符'),
  categoryId: z.string()
})

type FormValues = z.infer<typeof formSchema>

const EMPTY_FORM: FormValues = {
  datasourceId: '',
  name: '',
  code: '',
  sqlText: '',
  maxRows: '2000',
  cacheSeconds: '0',
  status: 1,
  remarks: '',
  categoryId: ''
}

/** One editable parameter row; the stable id keeps focus and order sane across removals. */
interface ParamRow {
  id: string
  name: string
  type: GoviewDatasetParamType
  required: boolean
  default: string
}

let paramRowSeq = 0

function nextParamRowId() {
  paramRowSeq += 1
  return `dataset-param-${paramRowSeq}`
}

function toParamRows(params: readonly GoviewDatasetParam[]): ParamRow[] {
  return params.map(param => ({
    id: nextParamRowId(),
    name: param.name,
    type: param.type,
    required: param.required,
    default: param.defaultValue ?? ''
  }))
}

/** Declares a row so the SQL and the parameter table agree (plan §5.3: the sets must be equal). */
export function diffSqlAndParams(
  sqlText: string,
  rows: readonly ParamRow[]
): { undeclared: string[]; unused: string[]; duplicated: string[] } {
  const declared = rows.map(row => row.name.trim()).filter(Boolean)
  const used = extractGoviewSqlPlaceholders(sqlText)

  return {
    undeclared: used.filter(name => !declared.includes(name)),
    unused: declared.filter(name => !used.includes(name)),
    duplicated: declared.filter((name, index) => declared.indexOf(name) !== index)
  }
}

/** The form's parameter rows in the backend wire shape; blank rows are dropped. */
function rowsToParams(rows: readonly ParamRow[]): GoviewDatasetParam[] {
  return rows
    .filter(row => row.name.trim())
    .map(row => ({
      name: row.name.trim(),
      type: row.type,
      required: row.required,
      defaultValue: row.default.trim() || null
    }))
}

/**
 * Builds the exact request body sent by the form.
 *
 * Exported so a test can pin the field names against the backend DTO without mounting the drawer.
 */
export function toDatasetReq(values: FormValues, rows: readonly ParamRow[]): GoviewDatasetReq {
  return {
    datasourceId: values.datasourceId,
    code: values.code.trim(),
    name: values.name.trim(),
    sqlText: values.sqlText.trim(),
    params: rowsToParams(rows),
    maxRows: Number(values.maxRows),
    cacheSeconds: Number(values.cacheSeconds),
    status: values.status as GoviewDatasetReq['status'],
    remarks: values.remarks.trim() || null,
    categoryId: values.categoryId || '0'
  }
}

interface DatasetFormDrawerProps {
  /** The dataset being edited, or `null` to create one. The list row is the only source of it. */
  readonly dataset: GoviewDatasetResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * Create and edit form for one dataset: datasource, SQL text, parameter table, limits and preview.
 *
 * The SQL/parameter consistency rules are mirrored locally so a mismatch is visible while typing; the
 * executor re-checks them, and its message is what the preview panel shows when it disagrees.
 */
export function DatasetFormDrawer({ dataset, open, onClose }: DatasetFormDrawerProps) {
  const queryClient = useQueryClient()
  const formRef = React.useRef<HTMLFormElement>(null)
  const isCreate = dataset === null
  const [rows, setRows] = React.useState<ParamRow[]>([])
  const [rowsError, setRowsError] = React.useState<string | null>(null)

  const datasources = useQuery({
    queryKey: goviewKeys.datasourceOptions(),
    queryFn: ({ signal }) => listGoviewDatasourceOptions(signal),
    enabled: open,
    staleTime: 30_000
  })

  const options = React.useMemo(() => {
    const list = (datasources.data?.list ?? []).map(item => ({
      value: String(item.id),
      label: `${item.name}（${item.code}）`,
      disabled: item.status !== 1
    }))

    // An edited dataset may point at a datasource the single page did not include; keep it visible.
    if (dataset && !list.some(option => option.value === String(dataset.datasourceId))) {
      list.unshift({
        value: String(dataset.datasourceId),
        label: dataset.datasourceName ?? `数据源 #${dataset.datasourceId}`,
        disabled: false
      })
    }

    return list
  }, [datasources.data, dataset])

  const truncated = Boolean(datasources.data && datasources.data.total > datasources.data.list.length)

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const mismatch = validateRows(value.sqlText, rows)

      if (mismatch) {
        setRowsError(mismatch)
        return
      }

      const body = toDatasetReq(value, rows)

      try {
        if (isCreate) {
          await createGoviewDataset(body)
        } else {
          await updateGoviewDataset(dataset.id, body)
        }
      } catch {
        // The HTTP layer already toasted why (SQL 非只读、编码重复、参数未声明); stay open for a fix.
        return
      }

      onClose()
      void queryClient.invalidateQueries({ queryKey: goviewKeys.datasetsRoot() })
      toast.add({ title: isCreate ? '新增数据集成功' : '修改数据集成功', type: 'success' })
    }
  })

  const submit = async () => {
    await form.validate('submit')
    await form.handleSubmit()

    requestAnimationFrame(() => {
      formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
    })
  }

  useFillFormOnce({
    open,
    isEdit: !isCreate,
    entityKey: dataset?.id,
    record: dataset ?? undefined,
    buildValues: ({ isEdit: editing, record }) =>
      editing && record
        ? {
            datasourceId: String(record.datasourceId),
            name: record.name ?? '',
            code: record.code ?? '',
            sqlText: record.sqlText ?? '',
            maxRows: String(record.maxRows ?? 2000),
            cacheSeconds: String(record.cacheSeconds ?? 0),
            status: record.status ?? 1,
            remarks: record.remarks ?? '',
            categoryId: record.categoryId ?? ''
          }
        : { ...EMPTY_FORM, datasourceId: options[0]?.value ?? '' },
    apply: values => form.reset(values, { keepDefaultValues: true }),
    onFilled: ({ isEdit: editing, record }) => {
      setRows(editing && record ? toParamRows(toGoviewDatasetParams(record.params)) : [])
      setRowsError(null)
    }
  })

  // A create may open before the datasources arrive; select the first usable one once they do.
  React.useEffect(() => {
    if (!open || dataset || datasources.data === undefined || form.state.values.datasourceId) {
      return
    }

    const first = options.find(option => !option.disabled) ?? options[0]
    if (first) {
      form.setFieldValue('datasourceId', first.value)
    }
  }, [open, dataset, datasources.data, options, form])

  const updateRow = (id: string, patch: Partial<ParamRow>) => {
    setRows(current => current.map(row => (row.id === id ? { ...row, ...patch } : row)))
    setRowsError(null)
  }

  const addRow = () => {
    setRows(current => [...current, { id: nextParamRowId(), name: '', type: 'STRING', required: false, default: '' }])
    setRowsError(null)
  }

  const removeRow = (id: string) => {
    setRows(current => current.filter(row => row.id !== id))
    setRowsError(null)
  }

  /** Fills one row per placeholder the SQL uses, which is the common case after writing the query. */
  const syncRowsToSql = () => {
    const sqlText = form.state.values.sqlText
    const used = extractGoviewSqlPlaceholders(sqlText)

    setRows(current => {
      const kept = current.filter(row => used.includes(row.name.trim()))
      const missing = used.filter(name => !kept.some(row => row.name.trim() === name))

      return [
        ...kept,
        ...missing.map(name => ({
          id: nextParamRowId(),
          name,
          type: 'STRING' as GoviewDatasetParamType,
          required: false,
          default: ''
        }))
      ]
    })
    setRowsError(null)
  }

  // `form.state` is a render-time snapshot, so the busy flag that disables every control is a
  // subscription; the two reads inside handlers may keep using `form.state`.
  const isSubmitting = useSelector(form.store, state => state.isSubmitting)
  const declaredParams: GoviewDatasetParam[] = rows
    .filter(row => row.name.trim())
    .map(row => ({ name: row.name.trim(), type: row.type, required: row.required, defaultValue: row.default || null }))

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isCreate ? '新增数据集' : '修改数据集'}
      icon={<Table2 className="size-4" />}
      width={48}
      canClose={() => !isSubmitting}
    >
      <form
        ref={formRef}
        noValidate
        className="flex min-h-0 flex-1 flex-col"
        onSubmit={event => {
          event.preventDefault()
          void submit()
        }}
      >
        <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
          <div className="flex flex-col gap-6">
            <section className="flex flex-col gap-4">
              <h3 className="text-sm font-medium text-foreground">基础配置</h3>

              <form.Field name="datasourceId" validators={{ onDynamic: formSchema.shape.datasourceId }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        数据源
                        <RequiredMark />
                      </FieldLabel>

                      {datasources.isPending && options.length === 0 ? (
                        <Skeleton className="h-8 w-full" />
                      ) : (
                        <Select
                          items={options}
                          value={field.state.value}
                          onValueChange={value => field.handleChange(value ?? '')}
                        >
                          <SelectTrigger className="w-full" aria-invalid={invalid}>
                            <SelectValue placeholder="请选择数据源" />
                          </SelectTrigger>
                          <SelectContent alignItemWithTrigger={false}>
                            {options.length > 0 ? (
                              <SelectGroup>
                                {options.map(option => (
                                  <SelectItem key={option.value} value={option.value} disabled={option.disabled}>
                                    <span className="flex items-center gap-1.5">
                                      <Database className="size-3.5 text-muted-foreground" />
                                      {option.label}
                                      {option.disabled ? (
                                        <span className="text-xs text-muted-foreground">（停用）</span>
                                      ) : null}
                                    </span>
                                  </SelectItem>
                                ))}
                              </SelectGroup>
                            ) : (
                              <Empty className="p-3">
                                <EmptyHeader>
                                  <EmptyMedia variant="icon">
                                    <Database />
                                  </EmptyMedia>
                                  <EmptyTitle>{datasources.isError ? '数据源加载失败' : '暂无可用数据源'}</EmptyTitle>
                                  <EmptyDescription>
                                    {datasources.isError ? '请关闭抽屉后重新打开重试' : '请先在「数据源管理」新建连接'}
                                  </EmptyDescription>
                                </EmptyHeader>
                              </Empty>
                            )}
                          </SelectContent>
                        </Select>
                      )}

                      {truncated ? (
                        <FieldDescription>数据源较多，下拉仅展示前 {DATASOURCE_OPTION_PAGE_SIZE} 条</FieldDescription>
                      ) : null}
                      <FieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <div className="grid gap-4 sm:grid-cols-2">
                <form.Field name="name" validators={{ onDynamic: formSchema.shape.name }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel htmlFor="dataset-name">
                          名称
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          id="dataset-name"
                          name="name"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          maxLength={100}
                          placeholder="例如：区域销售额"
                          disabled={isSubmitting}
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
                        <FieldLabel htmlFor="dataset-code">
                          编码
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          id="dataset-code"
                          name="code"
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          maxLength={30}
                          placeholder="例如：sales_by_region"
                          className="font-mono text-xs"
                          disabled={isSubmitting}
                          aria-invalid={invalid}
                        />
                        <FieldDescription>GoView 请求路径 /dataset/{'{code}'} 使用的编码</FieldDescription>
                        <FieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              </div>

              <form.Field name="categoryId">
                {field => (
                  <Field className="gap-1.5">
                    <FieldLabel htmlFor="dataset-category">分类</FieldLabel>
                    <GoviewCategoryTreeSelect
                      id="dataset-category"
                      bizType="dataset"
                      value={field.state.value}
                      onChange={field.handleChange}
                      disabled={isSubmitting}
                    />
                    <FieldDescription>清空或选择「未分类」后保存，数据集不再归入任何分类</FieldDescription>
                  </Field>
                )}
              </form.Field>
            </section>

            <section className="flex flex-col gap-4 border-t pt-4">
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-sm font-medium text-foreground">查询 SQL</h3>
                <Button type="button" variant="outline" size="sm" disabled={isSubmitting} onClick={syncRowsToSql}>
                  <Plus />
                  按占位符补参数
                </Button>
              </div>

              <form.Field name="sqlText" validators={{ onDynamic: formSchema.shape.sqlText }}>
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <Textarea
                        name="sqlText"
                        aria-label="查询 SQL"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        rows={10}
                        spellCheck={false}
                        className="min-h-48 font-mono text-xs"
                        placeholder={
                          'SELECT region, SUM(amount) AS amount\nFROM sales\nWHERE year = :year\nGROUP BY region'
                        }
                        disabled={isSubmitting}
                        aria-invalid={invalid}
                      />
                      <FieldDescription>
                        仅允许单条只读 SELECT（可用 WITH）。参数写成 :name，服务端按声明的类型绑定，不做字符串拼接
                      </FieldDescription>
                      <FieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <Field className="gap-2" data-invalid={Boolean(rowsError)}>
                <FieldLabel>参数定义</FieldLabel>

                {rows.length > 0 ? (
                  <div className="flex flex-col gap-1.5">
                    <div className="grid grid-cols-[minmax(0,1fr)_6.5rem_4.5rem_minmax(0,1fr)_2rem] items-center gap-2 px-1 text-xs text-muted-foreground">
                      <span>名称</span>
                      <span>类型</span>
                      <span className="text-center">必填</span>
                      <span>默认值</span>
                      <span />
                    </div>

                    {rows.map((row, index) => {
                      const nameInvalid = !PARAM_NAME_PATTERN.test(row.name.trim())

                      return (
                        <div
                          key={row.id}
                          className="grid grid-cols-[minmax(0,1fr)_6.5rem_4.5rem_minmax(0,1fr)_2rem] items-center gap-2"
                        >
                          <Input
                            aria-label={`参数名称 ${index + 1}`}
                            value={row.name}
                            maxLength={40}
                            placeholder="year"
                            className="font-mono text-xs"
                            aria-invalid={row.name.trim() !== '' && nameInvalid}
                            disabled={isSubmitting}
                            onChange={event => updateRow(row.id, { name: event.target.value })}
                          />
                          <Select
                            items={GOVIEW_PARAM_TYPE_OPTIONS}
                            value={row.type}
                            onValueChange={value =>
                              updateRow(row.id, { type: (value ?? 'STRING') as GoviewDatasetParamType })
                            }
                          >
                            <SelectTrigger className="w-full" size="sm">
                              <SelectValue />
                            </SelectTrigger>
                            <SelectContent alignItemWithTrigger={false}>
                              <SelectGroup>
                                {GOVIEW_PARAM_TYPE_OPTIONS.map(option => (
                                  <SelectItem key={option.value} value={option.value}>
                                    {option.label}
                                  </SelectItem>
                                ))}
                              </SelectGroup>
                            </SelectContent>
                          </Select>
                          <div className="flex justify-center">
                            <Switch
                              aria-label={`参数 ${row.name || index + 1} 必填`}
                              size="sm"
                              checked={row.required}
                              disabled={isSubmitting}
                              onCheckedChange={checked => updateRow(row.id, { required: checked })}
                            />
                          </div>
                          <Input
                            aria-label={`参数默认值 ${index + 1}`}
                            value={row.default}
                            maxLength={60}
                            placeholder="选填"
                            disabled={isSubmitting}
                            onChange={event => updateRow(row.id, { default: event.target.value })}
                          />
                          <Button
                            type="button"
                            variant="ghost"
                            size="icon-xs"
                            aria-label="删除该参数"
                            title="删除该参数"
                            disabled={isSubmitting}
                            onClick={() => removeRow(row.id)}
                          >
                            <Trash2 />
                          </Button>
                        </div>
                      )
                    })}
                  </div>
                ) : (
                  <p className="text-xs text-muted-foreground">未声明参数，SQL 中不能使用 :name 占位符</p>
                )}

                <div className="flex items-center gap-2">
                  <Button type="button" size="sm" variant="outline" disabled={isSubmitting} onClick={addRow}>
                    <Plus />
                    添加参数
                  </Button>
                </div>

                {rowsError ? (
                  <FieldError>{rowsError}</FieldError>
                ) : (
                  <FieldDescription>参数名需与 SQL 中的 :占位符 一一对应，多一个少一个都会被拒绝</FieldDescription>
                )}
              </Field>
            </section>

            <section className="flex flex-col gap-4 border-t pt-4">
              <h3 className="text-sm font-medium text-foreground">执行约束</h3>

              <div className="grid gap-4 sm:grid-cols-2">
                <form.Field name="maxRows" validators={{ onDynamic: formSchema.shape.maxRows }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel htmlFor="dataset-max-rows">
                          行数上限
                          <RequiredMark />
                        </FieldLabel>
                        <Input
                          id="dataset-max-rows"
                          name="maxRows"
                          type="number"
                          min={1}
                          max={10000}
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          placeholder="默认 2000"
                          disabled={isSubmitting}
                          aria-invalid={invalid}
                        />
                        <FieldDescription>超过上限的结果会被截断</FieldDescription>
                        <FieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>

                <form.Field name="cacheSeconds" validators={{ onDynamic: formSchema.shape.cacheSeconds }}>
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5" data-invalid={invalid}>
                        <FieldLabel htmlFor="dataset-cache-seconds">缓存秒数</FieldLabel>
                        <Input
                          id="dataset-cache-seconds"
                          name="cacheSeconds"
                          type="number"
                          min={0}
                          max={86400}
                          value={field.state.value}
                          onChange={event => field.handleChange(event.target.value)}
                          onBlur={field.handleBlur}
                          placeholder="0 表示不缓存"
                          disabled={isSubmitting}
                          aria-invalid={invalid}
                        />
                        <FieldDescription>GoView 默认每 30 秒轮询，缓存可减轻外部库压力</FieldDescription>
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
                      <FieldLabel htmlFor="dataset-remarks">备注</FieldLabel>
                      <Textarea
                        id="dataset-remarks"
                        name="remarks"
                        value={field.state.value}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                        maxLength={500}
                        rows={2}
                        placeholder="请输入备注（选填）"
                        disabled={isSubmitting}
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
                      <FieldLabel htmlFor="dataset-status">状态</FieldLabel>
                      <FieldDescription>
                        {field.state.value === 1 ? '启用后 GoView 可取数' : '停用后运行时取数返回 403'}
                      </FieldDescription>
                    </div>
                    <Switch
                      id="dataset-status"
                      checked={field.state.value === 1}
                      disabled={isSubmitting}
                      onCheckedChange={checked => field.handleChange(checked ? 1 : 2)}
                    />
                  </Field>
                )}
              </form.Field>
            </section>

            {/* Preview runs the stored SQL by id, so a create only explains itself until it is saved. */}
            <section className="flex flex-col gap-3 border-t pt-4">
              <h3 className="text-sm font-medium text-foreground">结果预览</h3>
              <DatasetPreviewPanel datasetId={isCreate ? null : dataset.id} params={declaredParams} />
            </section>
          </div>
        </div>

        <DrawerFooter>
          <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
            取消
          </Button>
          <Button type="submit" disabled={isSubmitting}>
            {isSubmitting ? (
              <>
                <Spinner />
                保存中
              </>
            ) : (
              '保存'
            )}
          </Button>
        </DrawerFooter>
      </form>
    </EntityDrawer>
  )
}

/**
 * Checks the parameter table against the SQL before saving.
 *
 * Returns the message shown above the table, or `null` when both sides agree. A blank row is ignored:
 * it is an in-progress addition, and the serializer drops it.
 */
export function validateRows(sqlText: string, rows: readonly ParamRow[]): string | null {
  const named = rows.filter(row => row.name.trim())

  for (const row of named) {
    if (!PARAM_NAME_PATTERN.test(row.name.trim())) {
      return `参数名「${row.name}」不合法：需以字母开头，仅含字母、数字、下划线`
    }
  }

  if (INTERPOLATION_PATTERN.test(sqlText)) {
    return 'SQL 含 ${} 拼接，请改用 :name 命名参数'
  }

  const { undeclared, unused, duplicated } = diffSqlAndParams(sqlText, rows)

  if (duplicated.length > 0) {
    return `参数名重复：${[...new Set(duplicated)].join('、')}`
  }

  if (undeclared.length > 0) {
    return `SQL 使用了未声明的参数：${undeclared.join('、')}。可点「按占位符补参数」`
  }

  if (unused.length > 0) {
    return `声明了 SQL 未使用的参数：${unused.join('、')}`
  }

  return null
}
