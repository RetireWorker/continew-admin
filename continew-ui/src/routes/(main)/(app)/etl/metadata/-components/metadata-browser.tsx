import * as React from 'react'

import { useMutation, useQuery } from '@tanstack/react-query'
import { Database, Eraser, Send, Trash2 } from 'lucide-react'

import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { QueryState } from '@/components/query-state'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Spinner } from '@/components/ui/spinner'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { toast } from '@/components/ui/toast'
import { useAvailableHeight } from '@/hooks/use-available-height'
import { usePermission } from '@/hooks/use-permission'
import {
  dropMetadataTable,
  ETL_DB_TYPE_LABELS,
  ETL_JDBC_DB_TYPES,
  ETL_PERMISSIONS,
  etlKeys,
  executeTableDdl,
  generateTableDdl,
  listEtlDatasources,
  listMetadataColumns,
  listMetadataTables,
  truncateMetadataTable,
  type EtlDbType
} from '@/lib/api/etl'
import { buildPreviewSql, quoteIdentifier } from '@/lib/etl/sql'
import { toIdValue } from '@/lib/etl/id'
import { cn } from 'cn'

import { DatasourceSelect, type DatasourceOption } from './datasource-select'
import { MetadataColumnsTable } from './metadata-columns-table'
import { SqlConsolePanel } from './sql-console-panel'

type MetadataTab = 'columns' | 'ddl' | 'sql'
type TableActionKind = 'truncate' | 'drop'

interface TableAction {
  readonly kind: TableActionKind
  readonly table: string
}

const DDL_TYPE_OPTIONS = ETL_JDBC_DB_TYPES.map(value => ({ value, label: ETL_DB_TYPE_LABELS[value] }))

/**
 * 元数据浏览：左侧选择数据源与表，右侧查看字段、生成 DDL 并执行 SQL。
 *
 * 源实现把 SQL 工作台并入本页「SQL 查询」页签，菜单 `/etl/sql-console` 已随之删除，因此这里不另建重复页面。
 */
export function MetadataBrowser() {
  const { hasPermission } = usePermission()
  const areaRef = React.useRef<HTMLDivElement>(null)
  useAvailableHeight(areaRef, '--metadata-available-height')

  const canDdl = hasPermission(ETL_PERMISSIONS.metadataDdl)
  const canQuery = hasPermission(ETL_PERMISSIONS.datasourceQuery)
  const canExecuteSql = hasPermission(ETL_PERMISSIONS.datasourceExecute)
  const canTruncate = hasPermission(ETL_PERMISSIONS.metadataTruncate)
  const canDrop = hasPermission(ETL_PERMISSIONS.metadataDrop)
  const canCreateTable = hasPermission(ETL_PERMISSIONS.metadataExecute)

  const [currentDsId, setCurrentDsId] = React.useState<string>()
  const [targetDsId, setTargetDsId] = React.useState<string>()
  const [currentTable, setCurrentTable] = React.useState('')
  const [tableFilter, setTableFilter] = React.useState('')
  const [activeTab, setActiveTab] = React.useState<MetadataTab>('columns')
  const [ddlTargetType, setDdlTargetType] = React.useState<EtlDbType>()
  const [sqlText, setSqlText] = React.useState('')
  const [tableAction, setTableAction] = React.useState<TableAction | null>(null)
  const [createTableOpen, setCreateTableOpen] = React.useState(false)

  const datasourceQuery = useQuery({
    queryKey: etlKeys.datasourceOptions(1),
    queryFn: ({ signal }) => listEtlDatasources({ page: 1, size: 200, status: 1 }, signal)
  })

  const datasources = React.useMemo(() => datasourceQuery.data?.list ?? [], [datasourceQuery.data])
  const datasourceOptions = React.useMemo<DatasourceOption[]>(
    () => datasources.map(item => ({ value: String(item.id), label: `${item.name} (${item.dbType})` })),
    [datasources]
  )
  const currentDbType = React.useMemo(
    () => datasources.find(item => item.id === currentDsId)?.dbType,
    [datasources, currentDsId]
  )

  const tablesQuery = useQuery({
    queryKey: etlKeys.metadataTables(currentDsId ?? null),
    queryFn: ({ signal }) => listMetadataTables(currentDsId!, signal),
    enabled: currentDsId !== undefined
  })

  const columnsQuery = useQuery({
    queryKey: etlKeys.metadataColumns(currentDsId ?? null, currentTable),
    queryFn: ({ signal }) => listMetadataColumns(currentDsId!, currentTable, signal),
    enabled: currentDsId !== undefined && currentTable !== '' && activeTab === 'columns'
  })

  const ddlQuery = useQuery({
    queryKey: etlKeys.metadataDdl(currentDsId ?? null, currentTable, ddlTargetType),
    queryFn: () => generateTableDdl(currentDsId!, currentTable, ddlTargetType),
    enabled: canDdl && currentDsId !== undefined && currentTable !== '' && activeTab === 'ddl'
  })

  const createTableMutation = useMutation({
    mutationFn: () => executeTableDdl(currentDsId!, currentTable, targetDsId!),
    onSuccess: data => {
      setCreateTableOpen(false)
      const message = data.messages?.length ? data.messages.join('; ') : '建表成功'
      toast.add({ title: message, type: 'success' })
    },
    onError: () => setCreateTableOpen(false)
  })

  const tableList = React.useMemo(() => tablesQuery.data ?? [], [tablesQuery.data])
  const filteredTables = React.useMemo(() => {
    const keyword = tableFilter.trim().toLowerCase()
    if (!keyword) {
      return tableList
    }
    return tableList.filter(table => table.toLowerCase().includes(keyword))
  }, [tableList, tableFilter])

  const dbTypeOf = (id: string | undefined) => datasources.find(item => item.id === id)?.dbType

  const handleSourceChange = (value: string | undefined) => {
    const nextId = toIdValue(value)
    setCurrentDsId(nextId)
    setCurrentTable('')
    setSqlText('')
    setDdlTargetType(dbTypeOf(nextId))
  }

  const handleTargetChange = (value: string | undefined) => {
    const nextId = toIdValue(value)
    setTargetDsId(nextId)
    if (nextId) {
      setDdlTargetType(dbTypeOf(nextId))
    }
  }

  const applyDefaultSql = (table: string) => {
    if (!table) {
      return
    }
    setSqlText(buildPreviewSql(quoteIdentifier(table, currentDbType), currentDbType, 100))
  }

  const handleTableClick = (table: string) => {
    setCurrentTable(table)
    if (activeTab === 'sql') {
      applyDefaultSql(table)
      return
    }
    setActiveTab('columns')
  }

  const handleTabChange = (value: MetadataTab) => {
    setActiveTab(value)
    if (value === 'sql' && !sqlText.trim() && currentTable) {
      applyDefaultSql(currentTable)
    }
  }

  const copyDdl = async () => {
    const content = ddlQuery.data ?? ''
    if (!content) {
      return
    }
    try {
      await navigator.clipboard.writeText(content)
      toast.add({ title: '已复制到剪贴板', type: 'success' })
    } catch {
      toast.add({ title: '复制失败，请手动复制', type: 'error' })
    }
  }

  const handleTableActionSuccess = () => {
    if (tableAction?.kind === 'drop' && currentTable === tableAction.table) {
      setCurrentTable('')
    }
  }

  const tableActionDescription =
    tableAction?.kind === 'drop'
      ? `删除后表结构与数据均不可恢复，确定删除表「${tableAction.table}」吗？`
      : tableAction
        ? `清空后表内数据将全部丢失且不可恢复，确定清空表「${tableAction.table}」吗？`
        : ''

  return (
    <>
      <div ref={areaRef} className="flex min-h-0 flex-1 flex-col">
        <div className="grid min-h-0 grid-cols-1 gap-4 lg:h-[var(--metadata-available-height)] lg:grid-cols-[17rem_minmax(0,1fr)]">
          <Card className="flex min-h-0 flex-col p-3">
            <div className="flex shrink-0 flex-col gap-2">
              <DatasourceSelect
                options={datasourceOptions}
                value={currentDsId === undefined ? undefined : String(currentDsId)}
                onChange={handleSourceChange}
                placeholder="请选择数据源"
                disabled={datasourceQuery.isPending}
              />
              <Input
                value={tableFilter}
                onChange={event => setTableFilter(event.target.value)}
                placeholder="搜索表名"
                className="h-8"
              />
            </div>

            <div className="mt-3 min-h-0 flex-1 overflow-auto lg:min-h-0">
              {currentDsId === undefined ? (
                <p className="px-1 py-6 text-center text-sm text-muted-foreground">请选择数据源</p>
              ) : tablesQuery.isPending ? (
                <div className="flex h-32 items-center justify-center">
                  <Spinner />
                </div>
              ) : tablesQuery.isError ? (
                <QueryState state="error" onRetry={() => void tablesQuery.refetch()} />
              ) : filteredTables.length === 0 ? (
                <QueryState state="empty" title={tableFilter ? '没有匹配的表' : '暂无表数据'} />
              ) : (
                <ul className="flex flex-col gap-0.5">
                  {filteredTables.map(table => {
                    const active = table === currentTable
                    return (
                      <li key={table}>
                        <div
                          role="button"
                          tabIndex={0}
                          onClick={() => handleTableClick(table)}
                          onKeyDown={event => {
                            if (event.key === 'Enter' || event.key === ' ') {
                              event.preventDefault()
                              handleTableClick(table)
                            }
                          }}
                          className={cn(
                            'group flex cursor-pointer items-center gap-2 rounded-md px-2 py-1.5 text-sm transition-colors outline-none hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring',
                            active && 'bg-primary text-primary-foreground hover:bg-primary'
                          )}
                        >
                          <Database className="size-4 shrink-0" />
                          <span className="min-w-0 flex-1 truncate" title={table}>
                            {table}
                          </span>
                          {canTruncate || canDrop ? (
                            <span className="flex shrink-0 items-center gap-0.5">
                              {canTruncate ? (
                                <Button
                                  type="button"
                                  variant="ghost"
                                  size="icon-xs"
                                  title="清空表"
                                  aria-label="清空表"
                                  className={cn(active && 'text-primary-foreground hover:bg-primary-foreground/20')}
                                  onClick={event => {
                                    event.stopPropagation()
                                    setTableAction({ kind: 'truncate', table })
                                  }}
                                >
                                  <Eraser />
                                </Button>
                              ) : null}
                              {canDrop ? (
                                <Button
                                  type="button"
                                  variant="ghost"
                                  size="icon-xs"
                                  title="删除表"
                                  aria-label="删除表"
                                  className={cn(
                                    'text-destructive hover:bg-destructive/10',
                                    active && 'text-primary-foreground'
                                  )}
                                  onClick={event => {
                                    event.stopPropagation()
                                    setTableAction({ kind: 'drop', table })
                                  }}
                                >
                                  <Trash2 />
                                </Button>
                              ) : null}
                            </span>
                          ) : null}
                        </div>
                      </li>
                    )
                  })}
                </ul>
              )}
            </div>
          </Card>

          <Card className="flex min-h-0 flex-col gap-3 p-4">
            <header className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex min-w-0 items-center gap-1.5 text-sm font-medium">
                {currentTable ? (
                  <>
                    <Database className="size-4 shrink-0 text-muted-foreground" />
                    <span className="truncate">{currentTable}</span>
                  </>
                ) : (
                  <span className="text-muted-foreground">请选择左侧表</span>
                )}
              </div>
              <div className="flex items-center gap-2">
                <DatasourceSelect
                  options={datasourceOptions}
                  value={targetDsId === undefined ? undefined : String(targetDsId)}
                  onChange={handleTargetChange}
                  placeholder="选择目标数据源"
                  className="w-56"
                  disabled={datasourceQuery.isPending}
                />
                {canCreateTable ? (
                  <Button
                    type="button"
                    size="sm"
                    disabled={!currentTable || targetDsId === undefined}
                    onClick={() => setCreateTableOpen(true)}
                  >
                    <Send />
                    一键建表
                  </Button>
                ) : null}
              </div>
            </header>

            <Tabs
              value={activeTab}
              onValueChange={value => handleTabChange(value as MetadataTab)}
              className="min-h-0 flex-1"
            >
              <TabsList className="shrink-0">
                <TabsTrigger value="columns">字段信息</TabsTrigger>
                {canDdl ? <TabsTrigger value="ddl">DDL 预览</TabsTrigger> : null}
                {canQuery ? <TabsTrigger value="sql">SQL 查询</TabsTrigger> : null}
              </TabsList>

              <TabsContent value="columns" className="flex min-h-0 flex-1 flex-col overflow-hidden">
                <MetadataColumnsTable
                  columns={columnsQuery.data ?? []}
                  isLoading={currentTable !== '' && columnsQuery.isPending}
                  isError={columnsQuery.isError}
                  onRetry={() => void columnsQuery.refetch()}
                />
              </TabsContent>

              {canDdl ? (
                <TabsContent value="ddl" className="flex min-h-0 flex-1 flex-col gap-2 overflow-hidden">
                  <div className="flex shrink-0 flex-wrap items-center gap-2">
                    <Button
                      type="button"
                      size="sm"
                      variant="outline"
                      disabled={!ddlQuery.data}
                      onClick={() => void copyDdl()}
                    >
                      复制
                    </Button>
                    <Select
                      value={ddlTargetType ?? ''}
                      onValueChange={value => setDdlTargetType(value ? (value as EtlDbType) : undefined)}
                    >
                      <SelectTrigger size="sm" className="w-40">
                        <SelectValue placeholder="目标库类型" />
                      </SelectTrigger>
                      <SelectContent>
                        <SelectGroup>
                          {DDL_TYPE_OPTIONS.map(option => (
                            <SelectItem key={option.value} value={option.value}>
                              {option.label}
                            </SelectItem>
                          ))}
                        </SelectGroup>
                      </SelectContent>
                    </Select>
                  </div>
                  {currentTable === '' ? (
                    <QueryState state="empty" title="请选择左侧表以生成 DDL" />
                  ) : ddlQuery.isPending ? (
                    <div className="flex h-40 items-center justify-center">
                      <Spinner />
                    </div>
                  ) : ddlQuery.isError ? (
                    <QueryState state="error" onRetry={() => void ddlQuery.refetch()} />
                  ) : ddlQuery.data ? (
                    <pre className="min-h-0 flex-1 overflow-auto rounded-lg border bg-muted/30 p-3 font-mono text-xs whitespace-pre">
                      <code>{ddlQuery.data}</code>
                    </pre>
                  ) : (
                    <QueryState state="empty" title="切换到 DDL 预览 Tab 自动生成" />
                  )}
                </TabsContent>
              ) : null}

              {canQuery ? (
                <TabsContent value="sql" className="flex min-h-0 flex-1 flex-col overflow-hidden">
                  <SqlConsolePanel
                    datasourceId={currentDsId}
                    sqlText={sqlText}
                    onSqlTextChange={setSqlText}
                    canQuery={canQuery}
                    canExecute={canExecuteSql}
                    resetKey={`${currentDsId ?? 'none'}:${currentTable}`}
                  />
                </TabsContent>
              ) : null}
            </Tabs>
          </Card>
        </div>
      </div>

      <DeleteConfirmDialog
        open={tableAction !== null}
        onClose={() => setTableAction(null)}
        title={tableAction?.kind === 'drop' ? '删除表' : '清空表'}
        description={tableActionDescription}
        confirmLabel={tableAction?.kind === 'drop' ? '删除' : '清空'}
        icon={tableAction?.kind === 'drop' ? <Trash2 /> : <Eraser />}
        action={() => {
          if (!tableAction || currentDsId === undefined) {
            return Promise.resolve()
          }
          return tableAction.kind === 'drop'
            ? dropMetadataTable(currentDsId, tableAction.table)
            : truncateMetadataTable(currentDsId, tableAction.table)
        }}
        invalidateKeys={tableAction?.kind === 'drop' ? [etlKeys.metadataTables(currentDsId ?? null)] : undefined}
        successMessage={
          tableAction ? `表「${tableAction.table}」已${tableAction.kind === 'drop' ? '删除' : '清空'}` : null
        }
        onSuccess={handleTableActionSuccess}
      />

      <AlertDialog open={createTableOpen} onOpenChange={setCreateTableOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>确认建表</AlertDialogTitle>
            <AlertDialogDescription>确定要将表「{currentTable}」的结构创建到目标数据源吗？</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={createTableMutation.isPending}>取消</AlertDialogCancel>
            <AlertDialogAction
              disabled={createTableMutation.isPending}
              onClick={event => {
                event.preventDefault()
                createTableMutation.mutate()
              }}
            >
              {createTableMutation.isPending ? <Spinner /> : null}
              确认建表
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  )
}
