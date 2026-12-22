import * as React from 'react'

import { useQuery } from '@tanstack/react-query'
import { Settings2 } from 'lucide-react'
import type { Node } from '@xyflow/react'

import { EntityDrawer } from '@/components/entity-drawer'
import { Button } from '@/components/ui/button'
import { Field, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { ScrollArea } from '@/components/ui/scroll-area'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Textarea } from '@/components/ui/textarea'
import {
  ETL_WRITE_MODE_LABELS,
  etlKeys,
  listDatasourceTables,
  listEtlDatasources,
  queryConnectorRules,
  type FieldMappingItem,
  type EtlWriteMode
} from '@/lib/api/etl'
import { filterConnectorRules, isJdbcConnector, needsDatasource } from '@/lib/etl/connector'
import { findDownstreamNode, findUpstreamNode, type DagGraph } from '@/lib/etl/dag'

import { DynamicRuleForm } from './dynamic-rule-form'
import { FieldMappingSection } from './field-mapping-section'

const WRITE_MODE_ITEMS = (Object.keys(ETL_WRITE_MODE_LABELS) as EtlWriteMode[]).map(value => ({
  value,
  label: ETL_WRITE_MODE_LABELS[value]
}))

type NodeData = Record<string, unknown>

interface NodeConfigDrawerProps {
  readonly node: Node | null
  readonly graph: DagGraph
  readonly open: boolean
  readonly onClose: () => void
  readonly onSave: (nodeId: string, data: NodeData) => void
}

/** DAG 节点配置抽屉：源/汇连接、表与写入模式，转换节点的映射/过滤/SQL/替换。 */
export function NodeConfigDrawer({ node, graph, open, onClose, onSave }: NodeConfigDrawerProps) {
  const [form, setForm] = React.useState<NodeData>({})

  React.useEffect(() => {
    if (open && node) setForm({ ...node.data })
  }, [open, node])

  const kind = String(form.kind ?? node?.type ?? '')
  const pluginName = String(form.pluginName ?? '')
  const datasourceId = form.datasourceId as number | undefined

  const datasources = useQuery({
    queryKey: etlKeys.datasourceOptions(),
    queryFn: () => listEtlDatasources({ page: 1, size: 200 }),
    enabled: open && (kind === 'SOURCE' || kind === 'SINK')
  })
  const datasourceItems = (datasources.data?.list ?? []).map(item => ({
    value: String(item.id),
    label: `${item.name}（${item.code}）`
  }))

  const tables = useQuery({
    queryKey: etlKeys.metadataTables(datasourceId ?? null),
    queryFn: () => listDatasourceTables(datasourceId as number),
    enabled: open && datasourceId !== undefined && (kind === 'SOURCE' || kind === 'SINK')
  })
  const tableItems = (tables.data ?? []).map(name => ({ value: name, label: name }))

  const rules = useQuery({
    queryKey: etlKeys.connectorRules(kind === 'SOURCE' ? 'source' : 'sink', pluginName),
    queryFn: () => queryConnectorRules(kind === 'SOURCE' ? 'source' : 'sink', pluginName),
    enabled: open && (kind === 'SOURCE' || kind === 'SINK') && Boolean(pluginName)
  })
  const filteredRules = React.useMemo(
    () => filterConnectorRules(rules.data?.optionRules ?? [], { jdbc: isJdbcConnector(pluginName) }),
    [rules.data, pluginName]
  )

  const patch = (next: NodeData) => setForm(current => ({ ...current, ...next }))

  if (!node) return null

  const save = () => {
    onSave(node.id, form)
    onClose()
  }

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title="节点配置"
      icon={<Settings2 className="size-4" />}
      width={42}
      description={String(form.label ?? '')}
    >
      <ScrollArea className="min-h-0 flex-1">
        <div className="space-y-4 p-4 text-sm">
          <Field>
            <FieldLabel>节点名称</FieldLabel>
            <Input value={String(form.label ?? '')} onChange={event => patch({ label: event.target.value })} />
          </Field>
          <div className="flex items-center gap-2 text-xs text-muted-foreground">
            <span>插件类型</span>
            <span className="font-mono text-foreground">{pluginName}</span>
            <span>·</span>
            <span>{kind}</span>
          </div>

          {kind === 'SOURCE' || kind === 'SINK' ? (
            <>
              {needsDatasource(pluginName) ? (
                <Field>
                  <FieldLabel>数据源</FieldLabel>
                  <Select
                    items={datasourceItems}
                    value={datasourceId === undefined ? '' : String(datasourceId)}
                    onValueChange={value =>
                      patch({ datasourceId: value ? Number(value) : undefined, tableName: undefined })
                    }
                  >
                    <SelectTrigger className="w-full">
                      <SelectValue placeholder="选择数据源" />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectGroup>
                        {datasourceItems.map(item => (
                          <SelectItem key={item.value} value={item.value}>
                            {item.label}
                          </SelectItem>
                        ))}
                      </SelectGroup>
                    </SelectContent>
                  </Select>
                </Field>
              ) : null}

              {kind === 'SOURCE' && datasourceId !== undefined ? (
                <>
                  <Field>
                    <FieldLabel>读取方式</FieldLabel>
                    <div className="flex h-9 items-center gap-4">
                      <label className="flex items-center gap-1">
                        <input
                          type="radio"
                          name="dag-read-mode"
                          checked={(form.readMode as string) !== 'SQL'}
                          onChange={() => patch({ readMode: 'TABLE' })}
                        />
                        数据表
                      </label>
                      <label className="flex items-center gap-1">
                        <input
                          type="radio"
                          name="dag-read-mode"
                          checked={(form.readMode as string) === 'SQL'}
                          onChange={() => patch({ readMode: 'SQL' })}
                        />
                        自定义 SQL
                      </label>
                    </div>
                  </Field>
                  {(form.readMode as string) === 'SQL' ? (
                    <Field>
                      <FieldLabel>自定义 SQL</FieldLabel>
                      <Textarea
                        value={String(form.customSql ?? '')}
                        rows={3}
                        className="font-mono text-xs"
                        onChange={event => patch({ customSql: event.target.value })}
                      />
                    </Field>
                  ) : (
                    <Field>
                      <FieldLabel>数据表</FieldLabel>
                      <TablePicker
                        items={tableItems}
                        value={String(form.tableName ?? '')}
                        onChange={value => patch({ tableName: value })}
                      />
                    </Field>
                  )}
                </>
              ) : null}

              {kind === 'SINK' ? (
                <>
                  <Field>
                    <FieldLabel>写入模式</FieldLabel>
                    <Select
                      items={WRITE_MODE_ITEMS.map(item => ({ value: item.value, label: item.label }))}
                      value={String(form.writeMode ?? 'INSERT')}
                      onValueChange={value => value && patch({ writeMode: value })}
                    >
                      <SelectTrigger className="w-full">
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
                  <Field>
                    <FieldLabel>Schema</FieldLabel>
                    <Input
                      value={String(form.schema ?? '')}
                      onChange={event => patch({ schema: event.target.value })}
                    />
                  </Field>
                  {form.writeMode === 'UPSERT' ? (
                    <Field>
                      <FieldLabel>主键字段</FieldLabel>
                      <Input
                        value={String(form.primaryKeys ?? '')}
                        placeholder="逗号分隔"
                        onChange={event => patch({ primaryKeys: event.target.value })}
                      />
                    </Field>
                  ) : null}
                  <Field>
                    <FieldLabel>目标表</FieldLabel>
                    <TablePicker
                      items={tableItems}
                      value={String(form.tableName ?? '')}
                      onChange={value => patch({ tableName: value })}
                    />
                  </Field>
                </>
              ) : null}

              {filteredRules.length > 0 ? (
                <div className="space-y-2 rounded-md border p-3">
                  <p className="text-sm font-medium">连接器参数</p>
                  <DynamicRuleForm
                    rules={filteredRules}
                    values={(form.config as Record<string, unknown>) ?? {}}
                    idPrefix={`node-${node.id}`}
                    onChange={(field, value) =>
                      patch({ config: { ...(form.config as Record<string, unknown> | undefined), [field]: value } })
                    }
                  />
                </div>
              ) : null}
            </>
          ) : null}

          {kind === 'TRANSFORM' && pluginName === 'FieldMapper' ? (
            <FieldMapperBody form={form} graph={graph} nodeId={node.id} onChange={patch} />
          ) : null}

          {kind === 'TRANSFORM' && pluginName === 'Filter' ? (
            <Field>
              <FieldLabel>过滤字段（JSON，字段 → 条件）</FieldLabel>
              <Textarea
                value={JSON.stringify(form.filterFields ?? {})}
                rows={3}
                className="font-mono text-xs"
                placeholder='{"age":"> 18"}'
                onChange={event => {
                  try {
                    patch({ filterFields: JSON.parse(event.target.value || '{}') })
                  } catch {
                    // 等待用户输入合法 JSON
                  }
                }}
              />
            </Field>
          ) : null}

          {kind === 'TRANSFORM' && pluginName === 'Sql' ? (
            <Field>
              <FieldLabel>SQL 语句</FieldLabel>
              <Textarea
                value={String(form.transformSql ?? '')}
                rows={5}
                className="font-mono text-xs"
                placeholder="SELECT id, name FROM source"
                onChange={event => patch({ transformSql: event.target.value })}
              />
            </Field>
          ) : null}

          {kind === 'TRANSFORM' && pluginName === 'Replace' ? (
            <>
              <Field>
                <FieldLabel>字段名</FieldLabel>
                <Input
                  value={String(form.replaceField ?? '')}
                  onChange={event => patch({ replaceField: event.target.value })}
                />
              </Field>
              <Field>
                <FieldLabel>替换规则（JSON）</FieldLabel>
                <Textarea
                  value={JSON.stringify(form.replaceRules ?? {})}
                  rows={3}
                  className="font-mono text-xs"
                  placeholder='{"旧值":"新值"}'
                  onChange={event => {
                    try {
                      patch({ replaceRules: JSON.parse(event.target.value || '{}') })
                    } catch {
                      // 等待合法 JSON
                    }
                  }}
                />
              </Field>
            </>
          ) : null}

          <div className="border-t pt-3">
            <Field>
              <FieldLabel>节点额外参数（JSON）</FieldLabel>
              <Textarea
                value={JSON.stringify(form.pluginConfig ?? {})}
                rows={3}
                className="font-mono text-xs"
                placeholder="{}"
                onChange={event => {
                  try {
                    patch({ pluginConfig: JSON.parse(event.target.value || '{}') })
                  } catch {
                    // 等待合法 JSON
                  }
                }}
              />
            </Field>
          </div>
        </div>
      </ScrollArea>

      <div className="flex justify-end gap-2 border-t p-3">
        <Button variant="outline" onClick={onClose}>
          取消
        </Button>
        <Button onClick={save}>保存节点配置</Button>
      </div>
    </EntityDrawer>
  )
}

function TablePicker({
  items,
  value,
  onChange
}: {
  readonly items: ReadonlyArray<{ value: string; label: string }>
  readonly value: string
  readonly onChange: (value: string) => void
}) {
  const [custom, setCustom] = React.useState('')
  return (
    <div className="space-y-2">
      <Select items={items} value={value} onValueChange={next => next !== null && onChange(next)}>
        <SelectTrigger className="w-full">
          <SelectValue placeholder="选择数据表" />
        </SelectTrigger>
        <SelectContent>
          <SelectGroup>
            {items.map(item => (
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

function FieldMapperBody({
  form,
  graph,
  nodeId,
  onChange
}: {
  readonly form: NodeData
  readonly graph: DagGraph
  readonly nodeId: string
  readonly onChange: (next: NodeData) => void
}) {
  const upstream = findUpstreamNode(graph, nodeId, 'SOURCE')
  const downstream = findDownstreamNode(graph, nodeId, 'SINK')
  const sourceData = (upstream?.data ?? {}) as Record<string, unknown>
  const sinkData = (downstream?.data ?? {}) as Record<string, unknown>
  const mappings = Array.isArray(form.fieldMappings) ? (form.fieldMappings as FieldMappingItem[]) : []

  return (
    <div className="space-y-2">
      <p className="text-xs text-muted-foreground">
        源：{String(sourceData.label ?? '-')} · 目标：{String(sinkData.label ?? '-')}
      </p>
      <FieldMappingSection
        sourceDatasourceId={sourceData.datasourceId as number | undefined}
        sinkDatasourceId={sinkData.datasourceId as number | undefined}
        sourceTable={sourceData.readMode === 'SQL' ? undefined : String(sourceData.tableName ?? '')}
        sourceSql={sourceData.readMode === 'SQL' ? String(sourceData.customSql ?? '') : undefined}
        sinkTable={String(sinkData.tableName ?? '')}
        value={JSON.stringify(mappings)}
        onChange={json => {
          try {
            onChange({ fieldMappings: JSON.parse(json) })
          } catch {
            // ignore
          }
        }}
      />
    </div>
  )
}
