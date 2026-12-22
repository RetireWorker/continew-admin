import * as React from 'react'

import { useQuery } from '@tanstack/react-query'
import { Plus, Trash2, Wand2 } from 'lucide-react'

import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Spinner } from '@/components/ui/spinner'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import {
  etlKeys,
  listSqlColumns,
  listTableColumns,
  type FieldMappingItem,
  type FieldMappingType,
  type MultiTableFieldMapping,
  type TableColumn
} from '@/lib/api/etl'
import {
  buildAutoMapping,
  compactMappings,
  createEmptyMapping,
  detectPrimaryKeys,
  parseMappingJson,
  resetMappingByType,
  resolveMultiTableCache
} from '@/lib/etl/mapping'

const TYPE_ITEMS: ReadonlyArray<{ value: FieldMappingType; label: string }> = [
  { value: 'AUTO', label: '自动匹配' },
  { value: 'MANUAL', label: '手动指定' },
  { value: 'DEFAULT', label: '默认值' },
  { value: 'CONSTANT', label: '常量' },
  { value: 'EXPRESSION', label: '表达式' },
  { value: 'REPLACE', label: '值替换' }
]

const COLUMN_STUB = (name: string): TableColumn => ({
  columnName: name,
  dataType: 0,
  typeName: '',
  columnSize: 0,
  nullable: true
})

interface MappingEditorProps {
  readonly idPrefix: string
  readonly sourceDatasourceId?: string
  readonly sinkDatasourceId?: string
  readonly sourceTable?: string
  readonly sinkTable?: string
  readonly sourceSql?: string
  readonly rows: readonly FieldMappingItem[]
  readonly onChange: (rows: FieldMappingItem[]) => void
}

function MappingEditor({
  idPrefix,
  sourceDatasourceId,
  sinkDatasourceId,
  sourceTable,
  sinkTable,
  sourceSql,
  rows,
  onChange
}: MappingEditorProps) {
  const useSql = Boolean(sourceSql?.trim())

  const sourceColumns = useQuery({
    queryKey: [
      ...etlKeys.metadataColumns(sourceDatasourceId ?? null, sourceTable ?? 'sql'),
      useSql ? 'sql' : 'table',
      sourceSql ?? ''
    ],
    queryFn: async (): Promise<string[]> => {
      if (sourceDatasourceId === undefined) return []
      if (useSql) return listSqlColumns(sourceDatasourceId, sourceSql as string)
      if (!sourceTable) return []
      const columns = await listTableColumns(sourceDatasourceId, sourceTable)
      return columns.map(column => column.columnName)
    },
    enabled: sourceDatasourceId !== undefined && (useSql ? Boolean(sourceSql?.trim()) : Boolean(sourceTable))
  })

  const sinkColumns = useQuery({
    queryKey: etlKeys.metadataColumns(sinkDatasourceId ?? null, sinkTable ?? ''),
    queryFn: () => listTableColumns(sinkDatasourceId as string, sinkTable as string),
    enabled: sinkDatasourceId !== undefined && Boolean(sinkTable)
  })

  const sourceNames = sourceColumns.data ?? []

  const handleAutoMap = () => {
    const auto = buildAutoMapping(
      sourceNames.map(COLUMN_STUB),
      (sinkColumns.data ?? []).map(column => column)
    )
    onChange(auto)
  }

  const updateRow = (index: number, patch: Partial<FieldMappingItem>) => {
    onChange(rows.map((row, i) => (i === index ? { ...row, ...patch } : row)))
  }

  const changeType = (index: number, type: FieldMappingType) => {
    onChange(rows.map((row, i) => (i === index ? resetMappingByType(row, type) : row)))
  }

  if (!sinkTable || sinkDatasourceId === undefined) {
    return <p className="py-4 text-center text-sm text-muted-foreground">请先在目标连接器步骤选择目标表</p>
  }

  return (
    <div className="space-y-2">
      <div className="flex items-center gap-2">
        <Button type="button" variant="outline" size="sm" className="gap-1" onClick={handleAutoMap}>
          <Wand2 />
          自动映射
        </Button>
        <Button
          type="button"
          variant="outline"
          size="sm"
          className="gap-1"
          onClick={() => onChange([...rows, createEmptyMapping()])}
        >
          <Plus />
          添加
        </Button>
        {sourceColumns.isFetching || sinkColumns.isFetching ? <Spinner className="size-3" /> : null}
        <span className="text-xs text-muted-foreground">共 {rows.length} 条映射</span>
      </div>

      <div className="overflow-auto rounded-md border">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead className="w-44">目标字段</TableHead>
              <TableHead className="w-28">映射类型</TableHead>
              <TableHead className="w-44">源字段 / 值</TableHead>
              <TableHead>取值</TableHead>
              <TableHead className="w-16 text-center">主键</TableHead>
              <TableHead className="w-12" />
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.length === 0 ? (
              <TableRow>
                <TableCell colSpan={6} className="py-6 text-center text-sm text-muted-foreground">
                  暂无映射，请点击「自动映射」或「添加」
                </TableCell>
              </TableRow>
            ) : (
              rows.map((row, index) => {
                const sourceDisabled = row.type === 'DEFAULT' || row.type === 'CONSTANT'
                return (
                  <TableRow key={`${idPrefix}-${index}`}>
                    <TableCell>
                      <Input
                        value={row.targetField}
                        placeholder="目标字段"
                        className="h-8 font-mono text-xs"
                        onChange={event => updateRow(index, { targetField: event.target.value })}
                      />
                    </TableCell>
                    <TableCell>
                      <Select
                        items={TYPE_ITEMS.map(item => ({ value: item.value, label: item.label }))}
                        value={row.type}
                        onValueChange={value => changeType(index, value as FieldMappingType)}
                      >
                        <SelectTrigger className="h-8 w-full">
                          <SelectValue />
                        </SelectTrigger>
                        <SelectContent>
                          <SelectGroup>
                            {TYPE_ITEMS.map(item => (
                              <SelectItem key={item.value} value={item.value}>
                                {item.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                    </TableCell>
                    <TableCell>
                      {sourceDisabled ? (
                        <Input value="-" readOnly disabled className="h-8 text-xs" />
                      ) : (
                        <Select
                          items={sourceNames.map(name => ({ value: name, label: name }))}
                          value={row.sourceField ?? ''}
                          onValueChange={value => updateRow(index, { sourceField: value })}
                        >
                          <SelectTrigger className="h-8 w-full">
                            <SelectValue placeholder="选择源字段" />
                          </SelectTrigger>
                          <SelectContent>
                            <SelectGroup>
                              {sourceNames.map(name => (
                                <SelectItem key={name} value={name}>
                                  {name}
                                </SelectItem>
                              ))}
                            </SelectGroup>
                          </SelectContent>
                        </Select>
                      )}
                    </TableCell>
                    <TableCell>
                      {row.type === 'DEFAULT' || row.type === 'CONSTANT' ? (
                        <Input
                          value={row.defaultValue ?? ''}
                          placeholder="默认值"
                          className="h-8 text-xs"
                          onChange={event => updateRow(index, { defaultValue: event.target.value })}
                        />
                      ) : row.type === 'EXPRESSION' ? (
                        <Input
                          value={row.expression ?? ''}
                          placeholder="如 age * 12"
                          className="h-8 font-mono text-xs"
                          onChange={event => updateRow(index, { expression: event.target.value })}
                        />
                      ) : row.type === 'REPLACE' ? (
                        <Input
                          value={row.replaceRule ? JSON.stringify(row.replaceRule) : '{}'}
                          placeholder='{"旧值":"新值"}'
                          className="h-8 font-mono text-xs"
                          onChange={event => {
                            try {
                              updateRow(index, { replaceRule: JSON.parse(event.target.value || '{}') })
                            } catch {
                              // 保持原值，等待用户输入合法 JSON
                            }
                          }}
                        />
                      ) : (
                        <span className="text-xs text-muted-foreground">同名字段直接映射</span>
                      )}
                    </TableCell>
                    <TableCell className="text-center">
                      <input
                        type="checkbox"
                        aria-label="主键"
                        checked={row.primaryKey === true}
                        onChange={event => updateRow(index, { primaryKey: event.target.checked })}
                      />
                    </TableCell>
                    <TableCell>
                      <Button
                        type="button"
                        variant="ghost"
                        size="icon-sm"
                        aria-label="删除映射"
                        onClick={() => onChange(rows.filter((_r, i) => i !== index))}
                      >
                        <Trash2 className="text-destructive" />
                      </Button>
                    </TableCell>
                  </TableRow>
                )
              })
            )}
          </TableBody>
        </Table>
      </div>
    </div>
  )
}

interface FieldMappingSectionProps {
  readonly sourceDatasourceId?: string
  readonly sinkDatasourceId?: string
  readonly sourceTable?: string
  readonly sinkTable?: string
  readonly sourceSql?: string
  readonly value: string
  readonly onChange: (json: string) => void
  readonly onPrimaryKeysChange?: (keys: string) => void
  readonly multiTable?: { sourceTables: string[]; sinkTables: string[] }
}

/**
 * 字段映射编辑器：单表输出扁平数组，多表输出按源表名分组的对象；勾选的主键汇总成 `sinkPrimaryKeys`。
 */
export function FieldMappingSection({
  sourceDatasourceId,
  sinkDatasourceId,
  sourceTable,
  sinkTable,
  sourceSql,
  value,
  onChange,
  onPrimaryKeysChange,
  multiTable
}: FieldMappingSectionProps) {
  const parsed = React.useMemo(() => parseMappingJson(value), [value])
  const isMulti = Boolean(multiTable && multiTable.sourceTables.length > 1)

  const cache = React.useMemo<MultiTableFieldMapping>(
    () => (isMulti ? resolveMultiTableCache(parsed, multiTable!.sourceTables) : {}),
    [isMulti, multiTable, parsed]
  )

  const singleRows: FieldMappingItem[] = Array.isArray(parsed) ? parsed : []

  const emitSingle = (rows: FieldMappingItem[]) => {
    onChange(JSON.stringify(compactMappings(rows)))
    onPrimaryKeysChange?.(detectPrimaryKeys(rows))
  }

  const emitMultiRows = (table: string, rows: FieldMappingItem[]) => {
    const next: MultiTableFieldMapping = { ...cache }
    if (rows.length > 0) next[table] = rows
    else delete next[table]
    onChange(JSON.stringify(next))
    const allKeys = Object.values(next)
      .flat()
      .filter(item => item.primaryKey && item.targetField)
      .map(item => item.targetField)
    onPrimaryKeysChange?.([...new Set(allKeys)].join(','))
  }

  if (isMulti) {
    const { sourceTables, sinkTables } = multiTable!
    return (
      <div className="space-y-4">
        {sourceTables.map((table, index) => (
          <div key={table} className="space-y-2 rounded-md border p-3">
            <div className="flex items-center gap-2 text-sm">
              <span className="font-mono text-xs">{table}</span>
              <span className="text-muted-foreground">→</span>
              <span className="font-mono text-xs">{sinkTables[index] ?? '-'}</span>
            </div>
            <MappingEditor
              idPrefix={`multi-${index}`}
              sourceDatasourceId={sourceDatasourceId}
              sinkDatasourceId={sinkDatasourceId}
              sourceTable={table}
              sinkTable={sinkTables[index]}
              rows={cache[table] ?? []}
              onChange={rows => emitMultiRows(table, rows)}
            />
          </div>
        ))}
      </div>
    )
  }

  return (
    <MappingEditor
      idPrefix="single"
      sourceDatasourceId={sourceDatasourceId}
      sinkDatasourceId={sinkDatasourceId}
      sourceTable={sourceTable}
      sinkTable={sinkTable}
      sourceSql={sourceSql}
      rows={singleRows}
      onChange={emitSingle}
    />
  )
}
