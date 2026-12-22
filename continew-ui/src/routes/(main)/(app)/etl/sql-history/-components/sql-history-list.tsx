import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { ColumnDef, PaginationState } from '@tanstack/react-table'
import { Eye, RotateCcw, Trash2 } from 'lucide-react'
import type { DateRange } from 'react-day-picker'

import { DataTable } from '@/components/data-table'
import { DateRangeFilter } from '@/components/date-range-filter'
import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { SuccessFailureCell } from '@/components/status-cell'
import { TableFillArea } from '@/components/table-fill-area'
import { TableToolbar } from '@/components/table-toolbar'
import { TextCell } from '@/components/text-cell'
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
import { Checkbox } from '@/components/ui/checkbox'
import { DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useLastRecord } from '@/hooks/use-last-record'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import {
  deleteEtlSqlHistory,
  ETL_PERMISSIONS,
  etlKeys,
  listEtlDatasources,
  listEtlSqlHistory,
  type EtlSqlHistoryPageQuery,
  type EtlSqlHistoryResp
} from '@/lib/api/etl'
import type { PageResp } from '@/lib/api/types'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { toDateTimeRangeQuery } from '@/lib/date-range'
import { toIdValue } from '@/lib/etl/id'

import { SqlHistoryDetailDrawer } from './sql-history-detail-drawer'
import { SqlTypeBadge } from './sql-type-badge'

const SQL_TYPE_ITEMS = [
  { value: 'all', label: '全部类型' },
  { value: 'SELECT', label: 'SELECT' },
  { value: 'INSERT', label: 'INSERT' },
  { value: 'UPDATE', label: 'UPDATE' },
  { value: 'DELETE', label: 'DELETE' },
  { value: 'CREATE', label: 'CREATE' },
  { value: 'ALTER', label: 'ALTER' },
  { value: 'DROP', label: 'DROP' }
]

const STATUS_ITEMS = [
  { value: 'all', label: '全部状态' },
  { value: '1', label: '成功' },
  { value: '2', label: '失败' }
]

const COLUMN_LABELS: Record<string, string> = {
  datasourceName: '数据源',
  sqlContent: 'SQL 摘要',
  sqlType: '类型',
  status: '状态',
  affectedRows: '影响行数',
  costMs: '耗时',
  createUserString: '执行人'
}

/** SQL 执行历史（菜单 `/etl/sql-history`）；支持按数据源/类型/状态/时间筛选、详情与删除。 */
export function EtlSqlHistoryList() {
  const [datasourceId, setDatasourceId] = React.useState<string | undefined>(undefined)
  const [sqlType, setSqlType] = React.useState<string | undefined>(undefined)
  const [status, setStatus] = React.useState<number | undefined>(undefined)
  const [dateRange, setDateRange] = React.useState<DateRange | undefined>(undefined)
  const [selectedIds, setSelectedIds] = React.useState<ReadonlySet<string>>(new Set())
  const [detailId, setDetailId] = React.useState<string | null>(null)
  const [deleting, setDeleting] = React.useState<EtlSqlHistoryResp | null>(null)
  const [batchConfirmOpen, setBatchConfirmOpen] = React.useState(false)
  const { hasPermission } = usePermission()
  const queryClient = useQueryClient()
  const fullscreen = useFullscreenTransition()
  const pageRowsRef = React.useRef<EtlSqlHistoryResp[]>([])

  const canGet = hasPermission(ETL_PERMISSIONS.sqlHistoryGet)
  const canDelete = hasPermission(ETL_PERMISSIONS.sqlHistoryDelete)

  const datasources = useQuery({
    queryKey: etlKeys.datasourceOptions(),
    queryFn: () => listEtlDatasources({ page: 1, size: 200 })
  })

  const datasourceItems = React.useMemo(
    () => [
      { value: 'all', label: '全部数据源' },
      ...(datasources.data?.list ?? []).map(item => ({ value: String(item.id), label: item.name }))
    ],
    [datasources.data]
  )

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: EtlSqlHistoryPageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        datasourceId,
        sqlType,
        status,
        createTime: toDateTimeRangeQuery(dateRange)
      }
      return {
        queryKey: etlKeys.sqlHistoryList(params),
        queryFn: (signal: AbortSignal) => listEtlSqlHistory(params, signal)
      }
    },
    [datasourceId, sqlType, status, dateRange]
  )

  const toggleRow = React.useCallback((id: string, checked: boolean) => {
    setSelectedIds(current => {
      const next = new Set(current)
      if (checked) next.add(id)
      else next.delete(id)
      return next
    })
  }, [])

  const toggleAll = React.useCallback((rows: EtlSqlHistoryResp[], checked: boolean) => {
    setSelectedIds(current => {
      const next = new Set(current)
      for (const row of rows) {
        if (checked) next.add(row.id)
        else next.delete(row.id)
      }
      return next
    })
  }, [])

  const batchDeleteMutation = useMutation({
    mutationFn: (ids: string[]) => Promise.all(ids.map(id => deleteEtlSqlHistory(id))),
    onSuccess: () => {
      toast.add({ title: '批量删除成功', type: 'success' })
      setSelectedIds(new Set())
      setBatchConfirmOpen(false)
      void queryClient.invalidateQueries({ queryKey: etlKeys.sqlHistoryLists() })
    }
  })

  const buildColumns = React.useCallback(
    (rowOffset: number): ColumnDef<DataTableFeatures, EtlSqlHistoryResp>[] => {
      const pageRows = pageRowsRef.current
      const allSelected = pageRows.length > 0 && pageRows.every(row => selectedIds.has(row.id))
      const someSelected = pageRows.some(row => selectedIds.has(row.id)) && !allSelected

      const columns: ColumnDef<DataTableFeatures, EtlSqlHistoryResp>[] = [
        {
          id: 'select',
          header: () => (
            <Checkbox
              aria-label="全选"
              checked={allSelected}
              indeterminate={someSelected}
              onCheckedChange={checked => toggleAll(pageRows, checked === true)}
            />
          ),
          enableHiding: false,
          enableSorting: false,
          size: 40,
          cell: ({ row }) => (
            <Checkbox
              aria-label={`选择记录 ${row.original.id}`}
              checked={selectedIds.has(row.original.id)}
              onCheckedChange={checked => toggleRow(row.original.id, checked === true)}
            />
          )
        },
        {
          id: 'index',
          header: '序号',
          enableHiding: false,
          cell: ({ row }) => <div className="tabular-nums">{rowOffset + row.index + 1}</div>
        },
        {
          accessorKey: 'datasourceName',
          header: '数据源',
          cell: ({ row }) => <TextCell value={row.original.datasourceName} />
        },
        {
          accessorKey: 'sqlContent',
          header: 'SQL 摘要',
          cell: ({ row }) => {
            const content = row.original.sqlContent
            const summary = content.length > 100 ? `${content.substring(0, 100)}...` : content
            return (
              <span className="block max-w-80 truncate font-mono text-xs text-muted-foreground" title={content}>
                {summary}
              </span>
            )
          }
        },
        {
          accessorKey: 'sqlType',
          header: () => <div className="text-center">类型</div>,
          cell: ({ row }) => (
            <div className="flex justify-center">
              <SqlTypeBadge sqlType={row.original.sqlType} />
            </div>
          )
        },
        {
          id: 'status',
          header: () => <div className="text-center">状态</div>,
          cell: ({ row }) => (
            <div className="flex justify-center">
              <SuccessFailureCell status={row.original.status} />
            </div>
          )
        },
        {
          accessorKey: 'affectedRows',
          header: () => <div className="text-center">影响行数</div>,
          cell: ({ row }) => <div className="text-center tabular-nums">{row.original.affectedRows ?? '-'}</div>
        },
        {
          accessorKey: 'costMs',
          header: () => <div className="text-center">耗时</div>,
          cell: ({ row }) => (
            <div
              className={
                row.original.costMs > 1000
                  ? 'text-center font-medium text-destructive tabular-nums'
                  : 'text-center tabular-nums'
              }
            >
              {row.original.costMs}ms
            </div>
          )
        },
        {
          accessorKey: 'createUserString',
          header: '执行人',
          cell: ({ row }) => <TextCell value={row.original.createUserString} />
        },
        {
          accessorKey: 'createTime',
          header: '执行时间',
          cell: ({ row }) => <TextCell value={row.original.createTime} />
        }
      ]

      if (canGet || canDelete) {
        columns.push({
          id: 'actions',
          header: () => <div className="text-center">操作</div>,
          enableHiding: false,
          cell: ({ row }) => (
            <div className="flex items-center justify-center">
              <RowActionsMenu
                primary={
                  canGet ? (
                    <Button
                      variant="ghost"
                      size="icon-sm"
                      aria-label="查看详情"
                      title="查看详情"
                      onClick={() => setDetailId(row.original.id)}
                    >
                      <Eye />
                    </Button>
                  ) : null
                }
                showMenu={canDelete}
              >
                {canDelete ? (
                  <DropdownMenuItem variant="destructive" onClick={() => setDeleting(row.original)}>
                    <Trash2 />
                    删除
                  </DropdownMenuItem>
                ) : null}
              </RowActionsMenu>
            </div>
          )
        })
      }

      return columns
    },
    [canDelete, canGet, selectedIds, toggleAll, toggleRow]
  )

  const { query, table, resetPage, resetColumns } = useListTable<EtlSqlHistoryResp, PageResp<EtlSqlHistoryResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  pageRowsRef.current = query.data?.list ?? []

  const reset = () => {
    setDatasourceId(undefined)
    setSqlType(undefined)
    setStatus(undefined)
    setDateRange(undefined)
    resetPage()
  }

  const filters = (
    <>
      <FilterSelect
        label="数据源"
        options={datasourceItems}
        value={datasourceId === undefined ? 'all' : String(datasourceId)}
        onValueChange={value => {
          setDatasourceId(toIdValue(value === 'all' ? undefined : value))
          resetPage()
        }}
        className="w-full sm:w-44"
      />
      <FilterSelect
        label="类型"
        options={SQL_TYPE_ITEMS}
        value={sqlType ?? 'all'}
        onValueChange={value => {
          setSqlType(!value || value === 'all' ? undefined : value)
          resetPage()
        }}
        className="w-full sm:w-36"
      />
      <FilterSelect
        label="状态"
        options={STATUS_ITEMS}
        value={status === undefined ? 'all' : String(status)}
        onValueChange={value => {
          setStatus(!value || value === 'all' ? undefined : Number(value))
          resetPage()
        }}
        className="w-full sm:w-32"
      />
      <DateRangeFilter
        value={dateRange}
        onChange={value => {
          setDateRange(value)
          resetPage()
        }}
        placeholder="执行时间范围"
        className="col-span-2 w-full sm:w-64"
      />
      <Button variant="outline" size="sm" className="col-span-2 gap-1 sm:col-span-1" onClick={reset}>
        <RotateCcw />
        重置
      </Button>
    </>
  )

  const actions = (
    <TableToolbar
      table={table}
      className="w-full xl:w-auto xl:justify-end"
      isRefreshing={query.isFetching && !query.isPending}
      isFullscreen={fullscreen.isFullscreen}
      onRefresh={() => void query.refetch()}
      onToggleFullscreen={fullscreen.toggleFullscreen}
      onResetColumns={resetColumns}
      columnLabels={COLUMN_LABELS}
      actions={
        canDelete ? (
          <Button
            variant="outline"
            className="gap-1 text-destructive hover:text-destructive"
            disabled={selectedIds.size === 0}
            onClick={() => setBatchConfirmOpen(true)}
          >
            <Trash2 />
            批量删除{selectedIds.size > 0 ? ` (${selectedIds.size})` : ''}
          </Button>
        ) : null
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="SQL 执行历史"
        description="记录元数据页执行的 SQL，支持按数据源、类型、状态与时间筛选"
        filters={filters}
        actions={actions}
        fullscreen={fullscreen}
      >
        <TableFillArea fullscreen={fullscreen}>
          <DataTable
            table={table}
            isLoading={query.isPending}
            isError={query.isError}
            isShowingPreviousRows={query.isPlaceholderData}
            onRetry={() => void query.refetch()}
            fillHeight
            emptyTitle="暂无执行历史"
            skeletonWidths={[
              'mx-auto w-4',
              'mx-auto w-6',
              'w-24',
              'w-56',
              'mx-auto w-16',
              'mx-auto w-16',
              'mx-auto w-12',
              'mx-auto w-12',
              'w-20',
              'w-32'
            ]}
          />
        </TableFillArea>
      </ListPageCard>

      <SqlHistoryDetailDrawer historyId={detailId} open={detailId !== null} onClose={() => setDetailId(null)} />

      <DeleteRowDialog
        record={deleting}
        onClose={() => setDeleting(null)}
        onDeleted={() => void queryClient.invalidateQueries({ queryKey: etlKeys.sqlHistoryLists() })}
      />

      <AlertDialog open={batchConfirmOpen} onOpenChange={setBatchConfirmOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>批量删除确认</AlertDialogTitle>
            <AlertDialogDescription>
              确定要删除选中的 {selectedIds.size} 条执行记录吗？删除后不可恢复。
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={batchDeleteMutation.isPending}>取消</AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              disabled={batchDeleteMutation.isPending}
              onClick={() => batchDeleteMutation.mutate([...selectedIds])}
            >
              {batchDeleteMutation.isPending ? <Spinner /> : null}
              删除
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  )
}

interface DeleteRowDialogProps {
  readonly record: EtlSqlHistoryResp | null
  readonly onClose: () => void
  readonly onDeleted: () => void
}

function DeleteRowDialog({ record, onClose, onDeleted }: DeleteRowDialogProps) {
  const shown = useLastRecord(record)
  return (
    <DeleteConfirmDialog
      open={record !== null}
      onClose={onClose}
      title="删除执行记录"
      description={shown ? `是否确定删除数据源「${shown.datasourceName}」的这条执行记录？` : '是否确定删除该记录？'}
      disabled={!record}
      action={async () => {
        if (record) {
          await deleteEtlSqlHistory(record.id)
          onDeleted()
        }
      }}
    />
  )
}
