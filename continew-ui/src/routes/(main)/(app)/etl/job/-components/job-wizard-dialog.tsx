import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ChevronLeft, ChevronRight, Save, Sparkles } from 'lucide-react'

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
import {
  createEtlJob,
  ETL_WRITE_MODE_LABELS,
  etlKeys,
  generateBaseConfig,
  getEtlJob,
  listConnectorTemplates,
  listDatasourceTables,
  listEtlDatasources,
  listEtlJobCategories,
  previewEtlJobConfigByForm,
  queryConnectorRules,
  queryConnectorTypes,
  updateEtlJob,
  type EtlJobMode,
  type EtlJobReq,
  type EtlSyncMode,
  type EtlWriteMode
} from '@/lib/api/etl'
import { allowedDatasourceDbTypes, filterConnectorRules, isJdbcConnector } from '@/lib/etl/connector'

import { DynamicRuleForm } from './dynamic-rule-form'
import { FieldMappingSection } from './field-mapping-section'
import { TransformRulesEditor } from './transform-rules-editor'

const STEPS = ['基础信息', '源连接器', '目标连接器', '映射配置', '高级配置'] as const

const WRITE_MODE_ITEMS = (Object.keys(ETL_WRITE_MODE_LABELS) as EtlWriteMode[]).map(value => ({
  value,
  label: ETL_WRITE_MODE_LABELS[value]
}))

const SYNC_MODE_ITEMS: ReadonlyArray<{ value: EtlSyncMode; label: string }> = [
  { value: 'FULL', label: '全量' },
  { value: 'INCREMENTAL', label: '增量' },
  { value: 'CUSTOM_SQL', label: '自定义 SQL' }
]

interface TableMappingRow {
  sourceTable: string
  sinkTable: string
  primaryKeys: string
}

interface JobFormState {
  jobName: string
  jobCode: string
  categoryId?: number
  jobMode: EtlJobMode
  editorMode: 'WIZARD' | 'DAG'
  remark: string
  sourceType: string
  sinkType: string
  sourceDatasourceId?: number
  sinkDatasourceId?: number
  syncMode: EtlSyncMode
  writeMode: EtlWriteMode
  sourceTable: string
  sinkTable: string
  sourceSql: string
  multiTableMode: boolean
  tableMappings: TableMappingRow[]
  incrementalMode: 'TIMESTAMP' | 'AUTO_INCREMENT'
  incrementalColumn: string
  incrementalStartValue: string
  incrementalWindowSeconds: string
  fieldMappingJson: string
  multiTableMappingJson: string
  transformConfigJson: string
  sinkPrimaryKeys: string
  jobConfigJson: string
  retryCount: string
  retryIntervalSeconds: string
  sourceConnectorConfigJson: string
  sinkConnectorConfigJson: string
  incrementalConfigJson: string
}

const EMPTY_FORM: JobFormState = {
  jobName: '',
  jobCode: '',
  categoryId: undefined,
  jobMode: 'BATCH',
  editorMode: 'WIZARD',
  remark: '',
  sourceType: 'Jdbc',
  sinkType: 'Jdbc',
  sourceDatasourceId: undefined,
  sinkDatasourceId: undefined,
  syncMode: 'FULL',
  writeMode: 'TRUNCATE_INSERT',
  sourceTable: '',
  sinkTable: '',
  sourceSql: '',
  multiTableMode: false,
  tableMappings: [],
  incrementalMode: 'TIMESTAMP',
  incrementalColumn: '',
  incrementalStartValue: '',
  incrementalWindowSeconds: '60',
  fieldMappingJson: '',
  multiTableMappingJson: '',
  transformConfigJson: '',
  sinkPrimaryKeys: '',
  jobConfigJson: '',
  retryCount: '0',
  retryIntervalSeconds: '60',
  sourceConnectorConfigJson: '',
  sinkConnectorConfigJson: '',
  incrementalConfigJson: ''
}

function parseJsonObject(json: string): Record<string, unknown> {
  if (!json.trim()) return {}
  try {
    const parsed = JSON.parse(json) as unknown
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, unknown>) : {}
  } catch {
    return {}
  }
}

interface JobWizardDialogProps {
  /** 修改的任务 ID；`null` 表示新增。 */
  readonly jobId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
  /** DAG 模式保存草稿后跳转设计器。 */
  readonly onOpenDesigner: (jobId: string | number) => void
}

/** 新增/修改任务的五步向导（基础信息 → 源 → 目标 → 映射 → 高级）。 */
export function JobWizardDialog({ jobId, open, onClose, onOpenDesigner }: JobWizardDialogProps) {
  const isEdit = jobId !== null
  const queryClient = useQueryClient()
  const [step, setStep] = React.useState(1)
  const [form, setForm] = React.useState<JobFormState>(EMPTY_FORM)
  const [error, setError] = React.useState<string | null>(null)
  const [previewConfig, setPreviewConfig] = React.useState('')

  const categories = useQuery({
    queryKey: etlKeys.categoryOptions(),
    queryFn: () => listEtlJobCategories({ size: 200 }),
    enabled: open
  })
  const datasources = useQuery({
    queryKey: etlKeys.datasourceOptions(),
    queryFn: () => listEtlDatasources({ page: 1, size: 200 }),
    enabled: open
  })
  const connectorTypes = useQuery({
    queryKey: etlKeys.connectorTypes(),
    queryFn: () => queryConnectorTypes(),
    enabled: open,
    staleTime: 5 * 60_000
  })
  const templates = useQuery({
    queryKey: etlKeys.templateOptions(),
    queryFn: () => listConnectorTemplates(),
    enabled: open
  })
  const detail = useQuery({
    queryKey: etlKeys.jobDetail(jobId),
    queryFn: () => getEtlJob(jobId as string | number),
    enabled: open && isEdit
  })

  React.useEffect(() => {
    if (!open) {
      setStep(1)
      setForm(EMPTY_FORM)
      setError(null)
      setPreviewConfig('')
    }
  }, [open])

  React.useEffect(() => {
    if (!open || !detail.data) return
    const job = detail.data
    setForm({
      jobName: job.jobName,
      jobCode: job.jobCode,
      categoryId: job.categoryId,
      jobMode: job.jobMode,
      editorMode: job.editorMode === 'DAG' ? 'DAG' : 'WIZARD',
      remark: job.remark ?? '',
      sourceType: job.sourceType,
      sinkType: job.sinkType,
      sourceDatasourceId: job.sourceDatasourceId,
      sinkDatasourceId: job.sinkDatasourceId,
      syncMode: job.syncMode ?? 'FULL',
      writeMode: job.writeMode ?? 'TRUNCATE_INSERT',
      sourceTable: job.sourceTable ?? '',
      sinkTable: job.sinkTable ?? '',
      sourceSql: job.sourceSql ?? '',
      multiTableMode: Boolean(job.multiTableMappingJson),
      tableMappings: parseTableMappings(job.multiTableMappingJson),
      incrementalMode: job.incrementalMode === 'AUTO_INCREMENT' ? 'AUTO_INCREMENT' : 'TIMESTAMP',
      incrementalColumn: job.incrementalColumn ?? '',
      incrementalStartValue: job.incrementalStartValue ?? '',
      incrementalWindowSeconds: String(job.incrementalWindowSeconds ?? 60),
      fieldMappingJson: job.fieldMappingJson ?? '',
      multiTableMappingJson: job.multiTableMappingJson ?? '',
      transformConfigJson: job.transformConfigJson ?? '',
      sinkPrimaryKeys: job.sinkPrimaryKeys ?? '',
      jobConfigJson: job.jobConfigJson ?? '',
      retryCount: String(job.retryCount ?? 0),
      retryIntervalSeconds: String(job.retryIntervalSeconds ?? 60),
      sourceConnectorConfigJson: job.sourceConnectorConfigJson ?? '',
      sinkConnectorConfigJson: job.sinkConnectorConfigJson ?? '',
      incrementalConfigJson: job.incrementalConfigJson ?? ''
    })
    setError(null)
  }, [detail.data, open])

  const patch = React.useCallback((next: Partial<JobFormState>) => {
    setForm(current => ({ ...current, ...next }))
  }, [])

  const datasourceList = datasources.data?.list ?? []
  const jdbcSource = isJdbcConnector(form.sourceType)
  const isCdc = form.sourceType.endsWith('-CDC')

  const filterDatasources = (pluginType: string) => {
    const allowed = allowedDatasourceDbTypes(pluginType)
    const list =
      allowed.length > 0
        ? datasourceList.filter(item => (allowed as readonly string[]).includes(item.dbType))
        : datasourceList
    return list.map(item => ({ value: String(item.id), label: `${item.name}（${item.code}）` }))
  }

  const sourcePluginOptions = React.useMemo(() => {
    const plugins = connectorTypes.data?.sourcePlugins ?? []
    const filtered = form.jobMode === 'STREAMING' ? plugins.filter(p => p.endsWith('-CDC')) : plugins
    return filtered.map(name => ({ value: name, label: name }))
  }, [connectorTypes.data, form.jobMode])

  const sinkPluginOptions = React.useMemo(
    () => (connectorTypes.data?.sinkPlugins ?? []).map(name => ({ value: name, label: name })),
    [connectorTypes.data]
  )

  const sourceRules = useQuery({
    queryKey: etlKeys.connectorRules('source', form.sourceType),
    queryFn: () => queryConnectorRules('source', form.sourceType),
    enabled: open && Boolean(form.sourceType)
  })
  const sinkRules = useQuery({
    queryKey: etlKeys.connectorRules('sink', form.sinkType),
    queryFn: () => queryConnectorRules('sink', form.sinkType),
    enabled: open && Boolean(form.sinkType)
  })
  const cdcRules = useQuery({
    queryKey: etlKeys.connectorRules('source', form.sourceType),
    queryFn: () => queryConnectorRules('source', form.sourceType),
    enabled: open && isCdc
  })

  const filteredSourceRules = React.useMemo(
    () => filterConnectorRules(sourceRules.data?.optionRules ?? [], { jdbc: jdbcSource }),
    [sourceRules.data, jdbcSource]
  )
  const filteredSinkRules = React.useMemo(
    () => filterConnectorRules(sinkRules.data?.optionRules ?? [], { jdbc: isJdbcConnector(form.sinkType) }),
    [sinkRules.data, form.sinkType]
  )
  const filteredCdcRules = React.useMemo(() => cdcRules.data?.optionRules ?? [], [cdcRules.data])

  const sourceTables = useQuery({
    queryKey: etlKeys.metadataTables(form.sourceDatasourceId ?? null),
    queryFn: () => listDatasourceTables(form.sourceDatasourceId as number),
    enabled: open && form.sourceDatasourceId !== undefined && jdbcSource
  })
  const sinkTables = useQuery({
    queryKey: etlKeys.metadataTables(form.sinkDatasourceId ?? null),
    queryFn: () => listDatasourceTables(form.sinkDatasourceId as number),
    enabled: open && form.sinkDatasourceId !== undefined && isJdbcConnector(form.sinkType)
  })

  const changeSourceType = (sourceType: string | null) => {
    if (!sourceType) return
    setForm(current => {
      const cdc = sourceType.endsWith('-CDC')
      return {
        ...current,
        sourceType,
        sourceConnectorConfigJson: '',
        sourceDatasourceId: undefined,
        sourceTable: '',
        syncMode: cdc ? 'FULL' : current.syncMode,
        writeMode: cdc ? 'UPSERT' : current.writeMode,
        jobMode: cdc ? 'STREAMING' : current.jobMode
      }
    })
  }

  const changeSinkType = (sinkType: string | null) => {
    if (!sinkType) return
    setForm(current => ({
      ...current,
      sinkType,
      sinkConnectorConfigJson: '',
      sinkDatasourceId: undefined,
      sinkTable: ''
    }))
  }

  const multiSourceTables = form.sourceTable.split(',').filter(Boolean)
  const multiSinkTables = form.sinkTable.split(',').filter(Boolean)

  const buildReq = (): EtlJobReq => {
    const incremental = form.syncMode === 'INCREMENTAL' && jdbcSource && !isCdc
    return {
      jobName: form.jobName.trim(),
      jobCode: form.jobCode.trim(),
      jobMode: form.jobMode,
      editorMode: form.editorMode,
      sourceType: form.sourceType,
      sinkType: form.sinkType,
      sourceDatasourceId: form.sourceDatasourceId,
      sinkDatasourceId: form.sinkDatasourceId,
      syncMode: form.syncMode,
      writeMode: form.writeMode,
      sourceTable: form.sourceTable.trim() || undefined,
      sinkTable: form.sinkTable.trim() || undefined,
      sourceSql: form.sourceSql.trim() || undefined,
      incrementalMode: incremental ? form.incrementalMode : undefined,
      incrementalColumn: incremental ? form.incrementalColumn.trim() || undefined : undefined,
      incrementalStartValue: incremental ? form.incrementalStartValue.trim() || undefined : undefined,
      incrementalWindowSeconds: incremental ? Number(form.incrementalWindowSeconds) || 60 : undefined,
      fieldMappingJson: form.fieldMappingJson || undefined,
      multiTableMappingJson: form.multiTableMode ? form.multiTableMappingJson || undefined : undefined,
      transformConfigJson: form.transformConfigJson || undefined,
      sinkPrimaryKeys: form.sinkPrimaryKeys || undefined,
      jobConfigJson: form.jobConfigJson.trim() || '{}',
      sourceConnectorConfigJson: form.sourceConnectorConfigJson || undefined,
      sinkConnectorConfigJson: form.sinkConnectorConfigJson || undefined,
      incrementalConfigJson: isCdc ? form.incrementalConfigJson || undefined : undefined,
      retryCount: Number(form.retryCount) || 0,
      retryIntervalSeconds: Number(form.retryIntervalSeconds) || 60,
      categoryId: form.categoryId,
      remark: form.remark.trim() || undefined
    }
  }

  const validateStep = (target: number): string | null => {
    if (target >= 1) {
      if (!form.jobName.trim()) return '请输入任务名称'
      if (!form.jobCode.trim()) return '请输入任务编码'
    }
    if (target >= 2 && form.editorMode === 'WIZARD') {
      if (!form.sourceType) return '请选择源连接器类型'
      if (isJdbcConnector(form.sourceType) && form.sourceDatasourceId === undefined) return '请选择源数据源'
      if (jdbcSource && !isCdc) {
        if (form.syncMode !== 'CUSTOM_SQL' && !form.sourceTable.trim()) return '请选择源表'
        if (form.syncMode === 'CUSTOM_SQL' && !form.sourceSql.trim()) return '请输入源 SQL'
        if (form.syncMode === 'INCREMENTAL' && !form.incrementalColumn.trim()) return '请输入增量字段'
      }
    }
    if (target >= 3 && form.editorMode === 'WIZARD') {
      if (!form.sinkType) return '请选择目标连接器类型'
      if (isJdbcConnector(form.sinkType) && form.sinkDatasourceId === undefined) return '请选择目标数据源'
      if (isJdbcConnector(form.sinkType) && !form.sinkTable.trim()) return '请选择目标表'
    }
    return null
  }

  const goNext = async () => {
    const message = validateStep(step)
    if (message) {
      setError(message)
      return
    }
    setError(null)
    if (step === 1 && form.editorMode === 'DAG') {
      await saveDraftAndDesign()
      return
    }
    if (step === 2) {
      autoBuildTableMappings()
    }
    setStep(current => Math.min(current + 1, 5))
  }

  const autoBuildTableMappings = () => {
    setForm(current => {
      const sources = current.sourceTable.split(',').filter(Boolean)
      const sinks = current.sinkTable.split(',').filter(Boolean)
      if (sources.length <= 1) return current
      const existing = new Map(current.tableMappings.map(row => [row.sourceTable, row]))
      const mappings = sources.map((src, index) => ({
        sourceTable: src,
        sinkTable: existing.get(src)?.sinkTable || sinks[index] || '',
        primaryKeys: existing.get(src)?.primaryKeys || ''
      }))
      return { ...current, multiTableMode: true, tableMappings: mappings }
    })
  }

  const saveMutation = useMutation({
    mutationFn: async () => {
      const body = buildReq()
      if (isEdit) {
        await updateEtlJob(jobId as string | number, body)
        return
      }
      await createEtlJob(body)
    },
    onSuccess: () => {
      toast.add({ title: isEdit ? '修改成功' : '新增成功', type: 'success' })
      onClose()
      void queryClient.invalidateQueries({ queryKey: etlKeys.jobLists() })
    }
  })

  const saveDraftAndDesign = async () => {
    const body = buildReq()
    if (!body.jobConfigJson) body.jobConfigJson = '{}'
    if (!body.dagJson) body.dagJson = JSON.stringify({ nodes: [], edges: [] })
    try {
      let id: string | number = jobId as string | number
      if (isEdit) {
        await updateEtlJob(id, body)
      } else {
        const created = await createEtlJob(body)
        id = created.id
      }
      void queryClient.invalidateQueries({ queryKey: etlKeys.jobLists() })
      onClose()
      onOpenDesigner(id)
    } catch {
      // 错误由 HTTP 层提示
    }
  }

  const generateConfig = async () => {
    if (!form.sourceType || !form.sinkType) {
      setError('请先选择源/目标连接器类型')
      return
    }
    try {
      const data = await generateBaseConfig({
        sourceType: form.sourceType,
        sinkType: form.sinkType,
        syncMode: form.syncMode,
        writeMode: form.writeMode
      })
      patch({ jobConfigJson: data.configJson })
      toast.add({ title: '已生成配置骨架', type: 'success' })
    } catch {
      toast.add({ title: '生成基础配置失败', type: 'error' })
    }
  }

  const previewRender = async () => {
    if (!form.jobConfigJson.trim()) {
      toast.add({ title: '请先生成或填写任务配置', type: 'warning' })
      return
    }
    try {
      const data = await previewEtlJobConfigByForm(buildReq())
      setPreviewConfig(prettyJson(data.renderedConfig))
      toast.add({ title: '渲染预览已加载', type: 'success' })
    } catch {
      toast.add({ title: '渲染预览失败', type: 'error' })
    }
  }

  const applyTemplate = (name: string | null) => {
    if (!name) return
    const tpl = (templates.data ?? []).find(item => item.name === name)
    if (!tpl) return
    const placeholders: Record<string, string> = {}
    if (form.sourceTable) placeholders.sourceTable = form.sourceTable
    if (form.sinkTable) placeholders.sinkTable = form.sinkTable
    patch({ jobConfigJson: replacePlaceholders(tpl.configJson, placeholders) })
    toast.add({ title: `已加载模板：${tpl.name}`, type: 'success' })
  }

  const templateItems = (templates.data ?? [])
    .filter(t => {
      if (t.sourceType && t.sourceType !== form.sourceType) return false
      if (t.sinkType && t.sinkType !== form.sinkType) return false
      if (t.syncMode && t.syncMode !== form.syncMode) return false
      return true
    })
    .map(t => ({ value: t.name, label: t.name }))

  const categoryItems = (categories.data?.list ?? []).map(item => ({ value: String(item.id), label: item.name }))

  const isSaving = saveMutation.isPending

  return (
    <Dialog open={open} onOpenChange={next => (!next && !isSaving ? onClose() : undefined)}>
      <DialogContent className="sm:max-w-4xl">
        <DialogHeader>
          <DialogTitle>{isEdit ? '修改任务' : '新增任务'}</DialogTitle>
          <DialogDescription>分步配置任务来源、目标与映射；可视化设计模式在第一步保存后进入画布。</DialogDescription>
        </DialogHeader>

        <div className="flex flex-wrap gap-1 text-sm">
          {STEPS.map((label, index) => {
            const num = index + 1
            return (
              <button
                key={label}
                type="button"
                className={`rounded px-2 py-1 ${num === step ? 'bg-primary text-primary-foreground' : 'text-muted-foreground hover:bg-muted'}`}
                onClick={() => {
                  if (num < step) setStep(num)
                }}
              >
                {num}. {label}
              </button>
            )
          })}
        </div>

        <div className="max-h-[60vh] overflow-y-auto pr-1">
          {error ? <FieldError className="mb-2">{error}</FieldError> : null}

          {step === 1 ? (
            <FieldGroup>
              <div className="grid gap-3 sm:grid-cols-2">
                <Field>
                  <FieldLabel>
                    任务名称
                    <RequiredMark />
                  </FieldLabel>
                  <Input
                    value={form.jobName}
                    maxLength={100}
                    onChange={event => patch({ jobName: event.target.value })}
                  />
                </Field>
                <Field>
                  <FieldLabel>
                    任务编码
                    <RequiredMark />
                  </FieldLabel>
                  <Input
                    value={form.jobCode}
                    maxLength={64}
                    className="font-mono"
                    onChange={event => patch({ jobCode: event.target.value })}
                  />
                </Field>
                <Field>
                  <FieldLabel>任务分类</FieldLabel>
                  <Select
                    items={categoryItems}
                    value={form.categoryId === undefined ? '' : String(form.categoryId)}
                    onValueChange={value => patch({ categoryId: value ? Number(value) : undefined })}
                  >
                    <SelectTrigger className="w-full">
                      <SelectValue placeholder="选择任务分类" />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectGroup>
                        {categoryItems.map(item => (
                          <SelectItem key={item.value} value={item.value}>
                            {item.label}
                          </SelectItem>
                        ))}
                      </SelectGroup>
                    </SelectContent>
                  </Select>
                </Field>
                <Field>
                  <FieldLabel>任务模式</FieldLabel>
                  <div className="flex h-9 items-center gap-4 text-sm">
                    <label className="flex items-center gap-2">
                      <input
                        type="radio"
                        name="etl-job-mode"
                        checked={form.jobMode === 'BATCH'}
                        onChange={() => patch({ jobMode: 'BATCH' })}
                      />
                      批处理
                    </label>
                    <label className="flex items-center gap-2">
                      <input
                        type="radio"
                        name="etl-job-mode"
                        checked={form.jobMode === 'STREAMING'}
                        onChange={() => patch({ jobMode: 'STREAMING' })}
                      />
                      流处理
                    </label>
                  </div>
                </Field>
              </div>
              <Field>
                <FieldLabel>编辑器模式</FieldLabel>
                <div className="flex h-9 items-center gap-4 text-sm">
                  <label className="flex items-center gap-2">
                    <input
                      type="radio"
                      name="etl-editor-mode"
                      checked={form.editorMode === 'WIZARD'}
                      onChange={() => patch({ editorMode: 'WIZARD' })}
                    />
                    向导模式
                  </label>
                  <label className="flex items-center gap-2">
                    <input
                      type="radio"
                      name="etl-editor-mode"
                      checked={form.editorMode === 'DAG'}
                      onChange={() => patch({ editorMode: 'DAG' })}
                    />
                    可视化设计
                  </label>
                </div>
                <FieldDescription>
                  向导模式：分步表单配置，适合单源单目标同步；可视化设计：拖拽式 DAG 画布，支持多源多目标、分流合并。
                </FieldDescription>
              </Field>
              <Field>
                <FieldLabel>备注</FieldLabel>
                <Textarea
                  value={form.remark}
                  maxLength={255}
                  rows={2}
                  onChange={event => patch({ remark: event.target.value })}
                />
              </Field>
            </FieldGroup>
          ) : null}

          {step === 2 ? (
            <FieldGroup>
              <div className="grid gap-3 sm:grid-cols-2">
                <Field>
                  <FieldLabel>
                    源连接器类型
                    <RequiredMark />
                  </FieldLabel>
                  <Select items={sourcePluginOptions} value={form.sourceType} onValueChange={changeSourceType}>
                    <SelectTrigger className="w-full">
                      <SelectValue placeholder="选择源连接器类型" />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectGroup>
                        {sourcePluginOptions.map(item => (
                          <SelectItem key={item.value} value={item.value}>
                            {item.label}
                          </SelectItem>
                        ))}
                      </SelectGroup>
                    </SelectContent>
                  </Select>
                </Field>
                {jdbcSource ? (
                  <Field>
                    <FieldLabel>
                      源数据源
                      <RequiredMark />
                    </FieldLabel>
                    <Select
                      items={filterDatasources(form.sourceType)}
                      value={form.sourceDatasourceId === undefined ? '' : String(form.sourceDatasourceId)}
                      onValueChange={value =>
                        patch({ sourceDatasourceId: value ? Number(value) : undefined, sourceTable: '' })
                      }
                    >
                      <SelectTrigger className="w-full">
                        <SelectValue placeholder="选择源数据源" />
                      </SelectTrigger>
                      <SelectContent>
                        <SelectGroup>
                          {filterDatasources(form.sourceType).map(item => (
                            <SelectItem key={item.value} value={item.value}>
                              {item.label}
                            </SelectItem>
                          ))}
                        </SelectGroup>
                      </SelectContent>
                    </Select>
                  </Field>
                ) : null}
              </div>

              {!isCdc && jdbcSource ? (
                <Field>
                  <FieldLabel>读取方式</FieldLabel>
                  <Select
                    items={SYNC_MODE_ITEMS.map(item => ({ value: item.value, label: item.label }))}
                    value={form.syncMode}
                    onValueChange={value => {
                      if (value) patch({ syncMode: value as EtlSyncMode })
                    }}
                  >
                    <SelectTrigger className="w-full sm:w-48">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectGroup>
                        {SYNC_MODE_ITEMS.map(item => (
                          <SelectItem key={item.value} value={item.value}>
                            {item.label}
                          </SelectItem>
                        ))}
                      </SelectGroup>
                    </SelectContent>
                  </Select>
                </Field>
              ) : null}

              {isCdc ? (
                <p className="rounded-md bg-muted/50 p-2 text-xs text-muted-foreground">
                  CDC 连接器自动启用变更捕获模式（流处理 + 更新或插入）。
                </p>
              ) : null}

              {jdbcSource && form.syncMode !== 'CUSTOM_SQL' && !isCdc ? (
                <Field>
                  <FieldLabel>多表模式</FieldLabel>
                  <div className="flex items-center gap-2">
                    <Switch
                      checked={form.multiTableMode}
                      onCheckedChange={checked => patch({ multiTableMode: checked })}
                    />
                    <span className="text-sm text-muted-foreground">开启后可选择多个源表，在映射步骤中配对目标表</span>
                  </div>
                </Field>
              ) : null}

              {jdbcSource && form.syncMode !== 'CUSTOM_SQL' ? (
                <Field>
                  <FieldLabel>源表</FieldLabel>
                  {form.multiTableMode ? (
                    <TableMultiSelect
                      options={(sourceTables.data ?? []).map(name => ({ value: name, label: name }))}
                      value={form.sourceTable}
                      onChange={value => patch({ sourceTable: value })}
                    />
                  ) : (
                    <TableSelect
                      options={(sourceTables.data ?? []).map(name => ({ value: name, label: name }))}
                      value={form.sourceTable}
                      onChange={value => patch({ sourceTable: value })}
                      placeholder="选择或输入源表名"
                    />
                  )}
                </Field>
              ) : null}

              {jdbcSource &&
              (form.syncMode === 'CUSTOM_SQL' || form.syncMode === 'FULL' || form.syncMode === 'INCREMENTAL') ? (
                <Field>
                  <FieldLabel>源 SQL{form.syncMode === 'CUSTOM_SQL' ? <RequiredMark /> : null}</FieldLabel>
                  <Textarea
                    value={form.sourceSql}
                    rows={3}
                    className="font-mono text-xs"
                    placeholder="自定义源 SQL（可选，CUSTOM_SQL 模式必填）"
                    onChange={event => patch({ sourceSql: event.target.value })}
                  />
                </Field>
              ) : null}

              {jdbcSource && form.syncMode === 'INCREMENTAL' && !isCdc ? (
                <div className="grid gap-3 sm:grid-cols-3">
                  <Field>
                    <FieldLabel>增量模式</FieldLabel>
                    <div className="flex h-9 items-center gap-3 text-sm">
                      <label className="flex items-center gap-1">
                        <input
                          type="radio"
                          name="etl-incr"
                          checked={form.incrementalMode === 'TIMESTAMP'}
                          onChange={() => patch({ incrementalMode: 'TIMESTAMP' })}
                        />
                        时间戳
                      </label>
                      <label className="flex items-center gap-1">
                        <input
                          type="radio"
                          name="etl-incr"
                          checked={form.incrementalMode === 'AUTO_INCREMENT'}
                          onChange={() => patch({ incrementalMode: 'AUTO_INCREMENT' })}
                        />
                        自增ID
                      </label>
                    </div>
                  </Field>
                  <Field>
                    <FieldLabel>
                      增量字段
                      <RequiredMark />
                    </FieldLabel>
                    <Input
                      value={form.incrementalColumn}
                      maxLength={64}
                      onChange={event => patch({ incrementalColumn: event.target.value })}
                    />
                  </Field>
                  <Field>
                    <FieldLabel>起始值</FieldLabel>
                    <Input
                      value={form.incrementalStartValue}
                      maxLength={100}
                      placeholder={form.incrementalMode === 'TIMESTAMP' ? '2026-01-01 00:00:00' : '从最早记录开始'}
                      onChange={event => patch({ incrementalStartValue: event.target.value })}
                    />
                  </Field>
                </div>
              ) : null}

              {isCdc && filteredCdcRules.length > 0 ? (
                <div className="space-y-2 rounded-md border p-3">
                  <p className="text-sm font-medium">CDC 配置</p>
                  <DynamicRuleForm
                    rules={filteredCdcRules}
                    values={parseJsonObject(form.incrementalConfigJson)}
                    idPrefix="cdc"
                    onChange={(field, value) => {
                      const current = parseJsonObject(form.incrementalConfigJson)
                      patch({ incrementalConfigJson: JSON.stringify({ ...current, [field]: value }) })
                    }}
                  />
                </div>
              ) : null}

              {filteredSourceRules.length > 0 ? (
                <div className="space-y-2 rounded-md border p-3">
                  <p className="text-sm font-medium">{jdbcSource ? '源连接器额外参数（可选）' : '源连接器参数'}</p>
                  <DynamicRuleForm
                    rules={filteredSourceRules}
                    values={parseJsonObject(form.sourceConnectorConfigJson)}
                    idPrefix="src"
                    onChange={(field, value) => {
                      const current = parseJsonObject(form.sourceConnectorConfigJson)
                      patch({ sourceConnectorConfigJson: JSON.stringify({ ...current, [field]: value }) })
                    }}
                  />
                </div>
              ) : null}
            </FieldGroup>
          ) : null}

          {step === 3 ? (
            <FieldGroup>
              <div className="grid gap-3 sm:grid-cols-2">
                <Field>
                  <FieldLabel>
                    目标连接器类型
                    <RequiredMark />
                  </FieldLabel>
                  <Select items={sinkPluginOptions} value={form.sinkType} onValueChange={changeSinkType}>
                    <SelectTrigger className="w-full">
                      <SelectValue placeholder="选择目标连接器类型" />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectGroup>
                        {sinkPluginOptions.map(item => (
                          <SelectItem key={item.value} value={item.value}>
                            {item.label}
                          </SelectItem>
                        ))}
                      </SelectGroup>
                    </SelectContent>
                  </Select>
                </Field>
                {isJdbcConnector(form.sinkType) ? (
                  <Field>
                    <FieldLabel>
                      目标数据源
                      <RequiredMark />
                    </FieldLabel>
                    <Select
                      items={filterDatasources(form.sinkType)}
                      value={form.sinkDatasourceId === undefined ? '' : String(form.sinkDatasourceId)}
                      onValueChange={value =>
                        patch({ sinkDatasourceId: value ? Number(value) : undefined, sinkTable: '' })
                      }
                    >
                      <SelectTrigger className="w-full">
                        <SelectValue placeholder="选择目标数据源" />
                      </SelectTrigger>
                      <SelectContent>
                        <SelectGroup>
                          {filterDatasources(form.sinkType).map(item => (
                            <SelectItem key={item.value} value={item.value}>
                              {item.label}
                            </SelectItem>
                          ))}
                        </SelectGroup>
                      </SelectContent>
                    </Select>
                  </Field>
                ) : null}
              </div>
              <Field>
                <FieldLabel>写入模式</FieldLabel>
                <Select
                  items={WRITE_MODE_ITEMS.map(item => ({ value: item.value, label: item.label }))}
                  value={form.writeMode}
                  onValueChange={value => {
                    if (value) patch({ writeMode: value as EtlWriteMode })
                  }}
                >
                  <SelectTrigger className="w-full sm:w-56">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectGroup>
                      {WRITE_MODE_ITEMS.map(item => (
                        <SelectItem key={item.value} value={item.value}>
                          {item.label}
                        </SelectItem>
                      ))}
                    </SelectGroup>
                  </SelectContent>
                </Select>
              </Field>
              {isJdbcConnector(form.sinkType) ? (
                <Field>
                  <FieldLabel>
                    目标表
                    <RequiredMark />
                  </FieldLabel>
                  {form.multiTableMode ? (
                    <TableMultiSelect
                      options={(sinkTables.data ?? []).map(name => ({ value: name, label: name }))}
                      value={form.sinkTable}
                      onChange={value => patch({ sinkTable: value })}
                    />
                  ) : (
                    <TableSelect
                      options={(sinkTables.data ?? []).map(name => ({ value: name, label: name }))}
                      value={form.sinkTable}
                      onChange={value => patch({ sinkTable: value })}
                      placeholder="选择或输入目标表名"
                    />
                  )}
                </Field>
              ) : null}
              {filteredSinkRules.length > 0 ? (
                <div className="space-y-2 rounded-md border p-3">
                  <p className="text-sm font-medium">
                    {isJdbcConnector(form.sinkType) ? '目标连接器额外参数（可选）' : '目标连接器参数'}
                  </p>
                  <DynamicRuleForm
                    rules={filteredSinkRules}
                    values={parseJsonObject(form.sinkConnectorConfigJson)}
                    idPrefix="sink"
                    onChange={(field, value) => {
                      const current = parseJsonObject(form.sinkConnectorConfigJson)
                      patch({ sinkConnectorConfigJson: JSON.stringify({ ...current, [field]: value }) })
                    }}
                  />
                </div>
              ) : null}
            </FieldGroup>
          ) : null}

          {step === 4 ? (
            <div className="space-y-4">
              {form.multiTableMode ? (
                <div className="space-y-2">
                  <p className="text-sm font-medium">表映射关系</p>
                  {form.tableMappings.length === 0 ? (
                    <p className="text-sm text-muted-foreground">源表少于两个或多表未选择，请在源步骤选择多个源表</p>
                  ) : (
                    form.tableMappings.map((row, index) => (
                      <div key={index} className="flex flex-wrap items-center gap-2">
                        <span className="w-40 truncate font-mono text-xs">{row.sourceTable}</span>
                        <span className="text-muted-foreground">→</span>
                        <Input
                          value={row.sinkTable}
                          className="h-8 w-44 font-mono text-xs"
                          placeholder="目标表"
                          onChange={event => {
                            const next = form.tableMappings.map((item, i) =>
                              i === index ? { ...item, sinkTable: event.target.value } : item
                            )
                            patch({
                              tableMappings: next,
                              multiTableMappingJson: JSON.stringify(next.filter(r => r.sourceTable && r.sinkTable))
                            })
                          }}
                        />
                        {form.writeMode === 'UPSERT' ? (
                          <Input
                            value={row.primaryKeys}
                            className="h-8 w-44 text-xs"
                            placeholder="主键字段，逗号分隔"
                            onChange={event => {
                              const next = form.tableMappings.map((item, i) =>
                                i === index ? { ...item, primaryKeys: event.target.value } : item
                              )
                              patch({
                                tableMappings: next,
                                multiTableMappingJson: JSON.stringify(next.filter(r => r.sourceTable && r.sinkTable))
                              })
                            }}
                          />
                        ) : null}
                      </div>
                    ))
                  )}
                </div>
              ) : null}

              <div className="space-y-2">
                <p className="text-sm font-medium">字段映射</p>
                <FieldMappingSection
                  sourceDatasourceId={form.sourceDatasourceId}
                  sinkDatasourceId={form.sinkDatasourceId}
                  sourceTable={form.sourceTable}
                  sinkTable={form.sinkTable}
                  sourceSql={form.sourceSql}
                  value={form.fieldMappingJson}
                  onChange={json => patch({ fieldMappingJson: json })}
                  onPrimaryKeysChange={keys => patch({ sinkPrimaryKeys: keys })}
                  multiTable={
                    form.multiTableMode ? { sourceTables: multiSourceTables, sinkTables: multiSinkTables } : undefined
                  }
                />
              </div>

              <div className="space-y-2">
                <p className="text-sm font-medium">转换规则（可选）</p>
                <TransformRulesEditor
                  value={form.transformConfigJson}
                  onChange={json => patch({ transformConfigJson: json })}
                />
              </div>
            </div>
          ) : null}

          {step === 5 ? (
            <FieldGroup>
              <div className="flex items-center gap-2">
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="gap-1"
                  onClick={() => void generateConfig()}
                >
                  <Sparkles />
                  生成骨架
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="gap-1"
                  onClick={() => void previewRender()}
                >
                  预览渲染
                </Button>
              </div>
              <Field>
                <FieldLabel>
                  任务配置
                  <RequiredMark />
                </FieldLabel>
                <Textarea
                  value={form.jobConfigJson}
                  rows={8}
                  className="font-mono text-xs"
                  placeholder="SeaTunnel 结构化配置 JSON（可点击「生成骨架」自动生成）"
                  onChange={event => patch({ jobConfigJson: event.target.value })}
                />
              </Field>
              {previewConfig ? (
                <pre className="max-h-60 overflow-auto rounded-md bg-muted/50 p-3 font-mono text-xs break-all whitespace-pre-wrap">
                  {previewConfig}
                </pre>
              ) : null}
              <div className="grid gap-3 sm:grid-cols-2">
                <Field>
                  <FieldLabel>失败自动重跑次数</FieldLabel>
                  <Input
                    inputMode="numeric"
                    value={form.retryCount}
                    onChange={event => patch({ retryCount: event.target.value.replace(/[^\d]/g, '') })}
                  />
                </Field>
                <Field>
                  <FieldLabel>重跑间隔（秒）</FieldLabel>
                  <Input
                    inputMode="numeric"
                    value={form.retryIntervalSeconds}
                    disabled={!Number(form.retryCount)}
                    onChange={event => patch({ retryIntervalSeconds: event.target.value.replace(/[^\d]/g, '') })}
                  />
                </Field>
              </div>
              <Field>
                <FieldLabel>配置模板</FieldLabel>
                <Select items={templateItems} value="" onValueChange={applyTemplate}>
                  <SelectTrigger className="w-full sm:w-72">
                    <SelectValue placeholder="选择模板后自动填充任务配置" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectGroup>
                      {templateItems.map(item => (
                        <SelectItem key={item.value} value={item.value}>
                          {item.label}
                        </SelectItem>
                      ))}
                    </SelectGroup>
                  </SelectContent>
                </Select>
                {templateItems.length === 0 ? <FieldDescription>没有匹配当前连接器类型的模板</FieldDescription> : null}
              </Field>
            </FieldGroup>
          ) : null}
        </div>

        <DialogFooter className="mt-2">
          {step > 1 ? (
            <Button type="button" variant="outline" onClick={() => setStep(current => current - 1)} disabled={isSaving}>
              <ChevronLeft />
              上一步
            </Button>
          ) : null}
          {step < 5 ? (
            <Button type="button" onClick={() => void goNext()} disabled={isSaving || (isEdit && detail.isPending)}>
              下一步
              <ChevronRight />
            </Button>
          ) : (
            <Button type="button" onClick={() => saveMutation.mutate()} disabled={isSaving}>
              {isSaving ? <Spinner /> : <Save />}
              保存
            </Button>
          )}
          <Button type="button" variant="ghost" onClick={onClose} disabled={isSaving}>
            取消
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

function TableSelect({
  options,
  value,
  onChange,
  placeholder
}: {
  readonly options: ReadonlyArray<{ value: string; label: string }>
  readonly value: string
  readonly onChange: (value: string) => void
  readonly placeholder: string
}) {
  const [custom, setCustom] = React.useState('')
  return (
    <div className="space-y-2">
      <Select
        items={options}
        value={value}
        onValueChange={next => {
          if (next !== null) onChange(next)
        }}
      >
        <SelectTrigger className="w-full">
          <SelectValue placeholder={placeholder} />
        </SelectTrigger>
        <SelectContent>
          <SelectGroup>
            {options.map(item => (
              <SelectItem key={item.value} value={item.value}>
                {item.label}
              </SelectItem>
            ))}
          </SelectGroup>
        </SelectContent>
      </Select>
      <div className="flex gap-2">
        <Input
          value={custom}
          placeholder="或手动输入表名"
          className="h-8 font-mono text-xs"
          onChange={event => setCustom(event.target.value)}
        />
        <Button
          type="button"
          variant="outline"
          size="sm"
          disabled={!custom.trim()}
          onClick={() => {
            onChange(custom.trim())
            setCustom('')
          }}
        >
          使用
        </Button>
      </div>
    </div>
  )
}

function TableMultiSelect({
  options,
  value,
  onChange
}: {
  readonly options: ReadonlyArray<{ value: string; label: string }>
  readonly value: string
  readonly onChange: (value: string) => void
}) {
  const selected = value.split(',').filter(Boolean)
  const toggle = (table: string) => {
    const next = selected.includes(table) ? selected.filter(item => item !== table) : [...selected, table]
    onChange(next.join(','))
  }
  return (
    <div className="flex flex-wrap gap-1 rounded-md border p-2">
      {options.length === 0 ? (
        <span className="text-xs text-muted-foreground">请先选择可用的数据源</span>
      ) : (
        options.map(item => {
          const active = selected.includes(item.value)
          return (
            <button
              key={item.value}
              type="button"
              className={`rounded px-2 py-0.5 text-xs ${active ? 'bg-primary text-primary-foreground' : 'bg-muted text-muted-foreground'}`}
              onClick={() => toggle(item.value)}
            >
              {item.label}
            </button>
          )
        })
      )}
    </div>
  )
}

function parseTableMappings(json?: string): TableMappingRow[] {
  if (!json || !json.trim()) return []
  try {
    const parsed = JSON.parse(json) as unknown
    if (!Array.isArray(parsed)) return []
    return parsed.map(item => {
      const row = item as Record<string, unknown>
      return {
        sourceTable: String(row.sourceTable ?? ''),
        sinkTable: String(row.sinkTable ?? ''),
        primaryKeys: String(row.primaryKeys ?? '')
      }
    })
  } catch {
    return []
  }
}

function prettyJson(json: string): string {
  try {
    return JSON.stringify(JSON.parse(json), null, 2)
  } catch {
    return json
  }
}

function replacePlaceholders(json: string, placeholders: Record<string, string>): string {
  const substitute = (text: string) => text.replace(/\$\{(\w+)\}/g, (match, key: string) => placeholders[key] ?? match)
  try {
    const visit = (value: unknown): unknown => {
      if (typeof value === 'string') return substitute(value)
      if (Array.isArray(value)) return value.map(visit)
      if (value && typeof value === 'object') {
        return Object.fromEntries(Object.entries(value as Record<string, unknown>).map(([k, v]) => [k, visit(v)]))
      }
      return value
    }
    return JSON.stringify(visit(JSON.parse(json)), null, 2)
  } catch {
    return substitute(json)
  }
}
