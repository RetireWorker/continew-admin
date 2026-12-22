import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { FileJson } from 'lucide-react'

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
  createEtlConfigTemplate,
  etlKeys,
  getEtlConfigTemplate,
  updateEtlConfigTemplate,
  type DisEnableStatus
} from '@/lib/api/etl'

/** 源界面提供的连接器类型（作为模板来源，仅用于元数据筛选）。 */
const CONNECTOR_TYPE_ITEMS = [
  { value: 'Jdbc', label: 'Jdbc（JDBC 数据库）' },
  { value: 'MySQL-CDC', label: 'MySQL-CDC（MySQL 变更捕获）' },
  { value: 'Oracle-CDC', label: 'Oracle-CDC（Oracle 变更捕获）' },
  { value: 'Postgres-CDC', label: 'Postgres-CDC（PostgreSQL 变更捕获）' },
  { value: 'FakeSource', label: 'FakeSource（模拟数据源）' },
  { value: 'Console', label: 'Console（控制台输出）' },
  { value: 'Kafka', label: 'Kafka' },
  { value: 'Pulsar', label: 'Pulsar' },
  { value: 'Elasticsearch', label: 'Elasticsearch' },
  { value: 'Hive', label: 'Hive' },
  { value: 'Hdfs', label: 'Hdfs' },
  { value: 'Clickhouse', label: 'Clickhouse' }
]

const SYNC_MODE_ITEMS = [
  { value: 'FULL', label: 'FULL（全量）' },
  { value: 'INCREMENTAL', label: 'INCREMENTAL（增量）' },
  { value: 'UPSERT', label: 'UPSERT（插入更新）' },
  { value: 'CUSTOM_SQL', label: 'CUSTOM_SQL（自定义SQL）' },
  { value: 'CDC', label: 'CDC（实时捕获）' }
]

const formSchema = z.object({
  name: z.string().trim().min(1, '请输入模板名称').max(100, '模板名称长度不能超过 100 个字符'),
  code: z.string().trim().min(1, '请输入模板编码').max(64, '模板编码长度不能超过 64 个字符'),
  sourceType: z.string(),
  sinkType: z.string(),
  syncMode: z.string(),
  description: z.string().trim().max(255, '描述长度不能超过 255 个字符'),
  configJson: z
    .string()
    .min(1, '请输入配置内容')
    .refine(value => {
      try {
        JSON.parse(value)
        return true
      } catch {
        return false
      }
    }, '配置内容需为合法 JSON'),
  placeholders: z.string().trim(),
  sort: z.string().refine(value => /^\d+$/.test(value) && Number(value) <= 9999, '排序需为 0-9999 的整数'),
  status: z.number().int().min(1).max(2)
})

type FormValues = z.infer<typeof formSchema>

const EMPTY_FORM: FormValues = {
  name: '',
  code: '',
  sourceType: '',
  sinkType: '',
  syncMode: '',
  description: '',
  configJson: '',
  placeholders: '',
  sort: '1',
  status: 1
}

const ALL_VALUE = '__all__'

interface EtlConfigTemplateFormDialogProps {
  readonly templateId: string | null
  readonly open: boolean
  readonly onClose: () => void
}

/** 新增/修改配置模板；配置内容要求是合法 JSON，与后端解析一致。 */
export function EtlConfigTemplateFormDialog({ templateId, open, onClose }: EtlConfigTemplateFormDialogProps) {
  const isEdit = templateId !== null
  const queryClient = useQueryClient()
  const [values, setValues] = React.useState<FormValues>(EMPTY_FORM)
  const [errors, setErrors] = React.useState<Partial<Record<keyof FormValues, string>>>({})

  const detail = useQuery({
    queryKey: etlKeys.templateDetail(templateId),
    queryFn: () => getEtlConfigTemplate(templateId as string),
    enabled: open && isEdit
  })

  React.useEffect(() => {
    if (!open) {
      setValues(EMPTY_FORM)
      setErrors({})
    }
  }, [open])

  React.useEffect(() => {
    if (!open || !detail.data) return
    setValues({
      name: detail.data.name,
      code: detail.data.code,
      sourceType: detail.data.sourceType ?? '',
      sinkType: detail.data.sinkType ?? '',
      syncMode: detail.data.syncMode ?? '',
      description: detail.data.description ?? '',
      configJson: detail.data.configJson ?? '',
      placeholders: detail.data.placeholders ?? '',
      sort: String(detail.data.sort ?? 0),
      status: detail.data.status
    })
    setErrors({})
  }, [detail.data, open])

  const mutation = useMutation({
    mutationFn: async (payload: FormValues) => {
      const body = {
        name: payload.name.trim(),
        code: payload.code.trim(),
        sourceType: payload.sourceType || undefined,
        sinkType: payload.sinkType || undefined,
        syncMode: payload.syncMode || undefined,
        description: payload.description.trim() || undefined,
        configJson: payload.configJson,
        placeholders: payload.placeholders.trim() || undefined,
        sort: Number(payload.sort),
        status: payload.status as DisEnableStatus
      }
      if (isEdit) {
        await updateEtlConfigTemplate(templateId, body)
        return
      }
      await createEtlConfigTemplate(body)
    },
    onSuccess: () => {
      onClose()
      void queryClient.invalidateQueries({ queryKey: etlKeys.templateLists() })
      void queryClient.invalidateQueries({ queryKey: etlKeys.templateOptions() })
      toast.add({ title: isEdit ? '修改成功' : '新增成功', type: 'success' })
    }
  })

  const handleSubmit = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const parsed = formSchema.safeParse(values)
    if (!parsed.success) {
      const next: Partial<Record<keyof FormValues, string>> = {}
      for (const issue of parsed.error.issues) {
        const key = issue.path[0] as keyof FormValues
        next[key] ??= issue.message
      }
      setErrors(next)
      return
    }
    setErrors({})
    mutation.mutate(parsed.data)
  }

  return (
    <Dialog open={open} onOpenChange={next => (!next && !mutation.isPending ? onClose() : undefined)}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <FileJson className="size-4" />
            {isEdit ? '修改配置模板' : '新增配置模板'}
          </DialogTitle>
          <DialogDescription>模板按源/目标连接器与同步模式过滤，任务高级配置步骤可选择套用。</DialogDescription>
        </DialogHeader>

        <form onSubmit={handleSubmit} noValidate>
          <FieldGroup>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field data-invalid={Boolean(errors.name)}>
                <FieldLabel htmlFor="etl-template-name">
                  模板名称
                  <RequiredMark />
                </FieldLabel>
                <Input
                  id="etl-template-name"
                  value={values.name}
                  maxLength={100}
                  onChange={event => setValues(current => ({ ...current, name: event.target.value }))}
                />
                {errors.name ? <FieldError>{errors.name}</FieldError> : null}
              </Field>
              <Field data-invalid={Boolean(errors.code)}>
                <FieldLabel htmlFor="etl-template-code">
                  模板编码
                  <RequiredMark />
                </FieldLabel>
                <Input
                  id="etl-template-code"
                  value={values.code}
                  maxLength={64}
                  className="font-mono"
                  onChange={event => setValues(current => ({ ...current, code: event.target.value }))}
                />
                {errors.code ? <FieldError>{errors.code}</FieldError> : null}
              </Field>
            </div>

            <div className="grid gap-4 sm:grid-cols-3">
              <Field>
                <FieldLabel htmlFor="etl-template-source">源连接器</FieldLabel>
                <Select
                  items={CONNECTOR_TYPE_ITEMS}
                  value={values.sourceType || ALL_VALUE}
                  onValueChange={value =>
                    setValues(current => ({ ...current, sourceType: value === ALL_VALUE ? '' : (value ?? '') }))
                  }
                >
                  <SelectTrigger id="etl-template-source" className="w-full">
                    <SelectValue placeholder="不限" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectGroup>
                      <SelectItem value={ALL_VALUE}>不限</SelectItem>
                      {CONNECTOR_TYPE_ITEMS.map(item => (
                        <SelectItem key={item.value} value={item.value}>
                          {item.label}
                        </SelectItem>
                      ))}
                    </SelectGroup>
                  </SelectContent>
                </Select>
              </Field>
              <Field>
                <FieldLabel htmlFor="etl-template-sink">目标连接器</FieldLabel>
                <Select
                  items={CONNECTOR_TYPE_ITEMS}
                  value={values.sinkType || ALL_VALUE}
                  onValueChange={value =>
                    setValues(current => ({ ...current, sinkType: value === ALL_VALUE ? '' : (value ?? '') }))
                  }
                >
                  <SelectTrigger id="etl-template-sink" className="w-full">
                    <SelectValue placeholder="不限" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectGroup>
                      <SelectItem value={ALL_VALUE}>不限</SelectItem>
                      {CONNECTOR_TYPE_ITEMS.map(item => (
                        <SelectItem key={item.value} value={item.value}>
                          {item.label}
                        </SelectItem>
                      ))}
                    </SelectGroup>
                  </SelectContent>
                </Select>
              </Field>
              <Field>
                <FieldLabel htmlFor="etl-template-sync-mode">同步模式</FieldLabel>
                <Select
                  items={SYNC_MODE_ITEMS}
                  value={values.syncMode || ALL_VALUE}
                  onValueChange={value =>
                    setValues(current => ({ ...current, syncMode: value === ALL_VALUE ? '' : (value ?? '') }))
                  }
                >
                  <SelectTrigger id="etl-template-sync-mode" className="w-full">
                    <SelectValue placeholder="不限" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectGroup>
                      <SelectItem value={ALL_VALUE}>不限</SelectItem>
                      {SYNC_MODE_ITEMS.map(item => (
                        <SelectItem key={item.value} value={item.value}>
                          {item.label}
                        </SelectItem>
                      ))}
                    </SelectGroup>
                  </SelectContent>
                </Select>
              </Field>
            </div>

            <Field data-invalid={Boolean(errors.description)}>
              <FieldLabel htmlFor="etl-template-description">描述</FieldLabel>
              <Input
                id="etl-template-description"
                value={values.description}
                maxLength={255}
                onChange={event => setValues(current => ({ ...current, description: event.target.value }))}
              />
              {errors.description ? <FieldError>{errors.description}</FieldError> : null}
            </Field>

            <Field data-invalid={Boolean(errors.configJson)}>
              <FieldLabel htmlFor="etl-template-config">
                配置内容
                <RequiredMark />
              </FieldLabel>
              <Textarea
                id="etl-template-config"
                value={values.configJson}
                rows={8}
                className="font-mono text-xs"
                placeholder="SeaTunnel 配置 JSON"
                onChange={event => setValues(current => ({ ...current, configJson: event.target.value }))}
              />
              <FieldDescription>套用模板时会递归替换字符串值中的 {'${key}'} 占位符。</FieldDescription>
              {errors.configJson ? <FieldError>{errors.configJson}</FieldError> : null}
            </Field>

            <Field>
              <FieldLabel htmlFor="etl-template-placeholders">占位符说明</FieldLabel>
              <Textarea
                id="etl-template-placeholders"
                value={values.placeholders}
                rows={3}
                className="font-mono text-xs"
                placeholder='JSON 格式的占位符定义，如 {"tableName":"目标表名"}'
                onChange={event => setValues(current => ({ ...current, placeholders: event.target.value }))}
              />
            </Field>

            <div className="grid gap-4 sm:grid-cols-2">
              <Field data-invalid={Boolean(errors.sort)}>
                <FieldLabel htmlFor="etl-template-sort">排序</FieldLabel>
                <Input
                  id="etl-template-sort"
                  inputMode="numeric"
                  value={values.sort}
                  onChange={event => setValues(current => ({ ...current, sort: event.target.value }))}
                />
                {errors.sort ? <FieldError>{errors.sort}</FieldError> : null}
              </Field>
              <Field>
                <FieldLabel htmlFor="etl-template-status">状态</FieldLabel>
                <div className="flex h-8 items-center gap-2">
                  <Switch
                    id="etl-template-status"
                    checked={values.status === 1}
                    onCheckedChange={checked => setValues(current => ({ ...current, status: checked ? 1 : 2 }))}
                  />
                  <span className="text-sm text-muted-foreground">{values.status === 1 ? '启用' : '禁用'}</span>
                </div>
              </Field>
            </div>
          </FieldGroup>

          <DialogFooter className="mt-4">
            <Button type="button" variant="outline" onClick={onClose} disabled={mutation.isPending}>
              取消
            </Button>
            <Button type="submit" disabled={mutation.isPending || (isEdit && detail.isPending)}>
              {mutation.isPending ? <Spinner /> : null}
              {isEdit ? '保存' : '新增'}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
