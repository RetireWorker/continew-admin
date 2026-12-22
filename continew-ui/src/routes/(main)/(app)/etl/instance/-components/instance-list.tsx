import * as React from 'react'

import { useMutation, useQueryClient } from '@tanstack/react-query'
import type { ColumnDef, PaginationState } from '@tanstack/react-table'
import { endOfDay, format, startOfDay } from 'date-fns'
import { Eraser, Eye, RotateCcw, Trash2 } from 'lucide-react'
import type { DateRange } from 'react-day-picker'

import { DataTable } from '@/components/data-table'
import { DateRangeFilter } from '@/components/date-range-filter'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusBadge } from '@/components/status-cell'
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
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'
import { DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { Field, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import {
  batchDeleteEtlInstances,
  cleanupEtlInstances,
  ETL_INSTANCE_STATUS_LABELS,
  ETL_PERMISSIONS,
  ETL_TERMINAL_INSTANCE_STATUSES,
  ETL_TRIGGER_TYPE_LABELS,
  etlKeys,
  listEtlInstances,
  rerunEtlInstance,
  stopEtlInstance,
  type EtlInstanceStatus,
  type EtlJobInstancePageQuery,
  type EtlJobInstanceResp,
  type EtlTriggerType
} from '@/lib/api/etl'
import type { PageResp } from '@/lib/api/types'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { toIdValue } from '@/lib/etl/id'

import { InstanceDetailDrawer } from './instance-detail-drawer'
import { JobDetailDrawer } from '../../job/-components/job-detail-drawer'

const STATUS_ITEMS = [
  { value: 'all', label: '全部状态' },
  { value: 'PENDING_SUBMIT', label: '待提交' },
  { value: 'SUBMITTING', label: '提交中' },
  { value: 'RUNNING', label: '运行中' },
  { value: 'SUCCESS', label: '成功' },
  { value: 'FAILED', label: '失败' },
  { value: 'STOPPED', label: '已停止' },
  { value: 'CANCELED', label: '已取消' }
]

const TRIGGER_ITEMS = [
  { value: 'all', label: '全部触发方式' },
  { value: 'MANUAL', label: '手工执行' },
  { value: 'SCHEDULED', label: '定时执行' },
  { value: 'RERUN', label: '重跑' }
]

const STATUS_TONE: Record<string, 'info' | 'success' | 'danger' | 'caution' | 'neutral'> = {
  PENDING_SUBMIT: 'neutral',
  SUBMITTING: 'info',
  RUNNING: 'info',
  SUCCESS: 'success',
  FAILED: 'danger',
  STOPPING: 'caution',
  STOPPED: 'neutral',
  CANCELED: 'neutral'
}

const COLUMN_LABELS: Record<string, string> = {
  engineJobId: '引擎任务 ID',
  triggerType: '触发方式',
  status: '状态',
  sourceCount: '源读取',
  sinkCount: '目标写入',
  durationMs: '耗时'
}

/** 实例监控（菜单 `/etl/instance`）：筛选、详情、停止/重跑、清理历史。 */
export function EtlInstanceList() {
  const [jobId, setJobId] = React.useState('')
  const [status, setStatus] = React.useState<EtlInstanceStatus | undefined>(undefined)
  const [triggerType, setTriggerType] = React.useState<EtlTriggerType | undefined>(undefined)
  const [dateRange, setDateRange] = React.useState<DateRange | undefined>(undefined)
  const [selectedIds, setSelectedIds] = React.useState<ReadonlySet<string>>(new Set())
  const [detailId, setDetailId] = React.useState<string | null>(null)
  const [jobDetailId, setJobDetailId] = React.useState<string | number | null>(null)
  const [batchOpen, setBatchOpen] = React.useState(false)
  const [deletingId, setDeletingId] = React.useState<string | null>(null)
  const [cleanupOpen, setCleanupOpen] = React.useState(false)
  const [retentionDays, setRetentionDays] = React.useState('30')
  const { hasPermission } = usePermission()
  const queryClient = useQueryClient()
  const fullscreen = useFullscreenTransition()
  const pageRowsRef = React.useRef<EtlJobInstanceResp[]>([])

  const canStop = hasPermission(ETL_PERMISSIONS.instanceStop)
  const canRerun = hasPermission(ETL_PERMISSIONS.instanceRerun)
  const canDelete = hasPermission(ETL_PERMISSIONS.instanceDelete)
  const canClean = hasPermission(ETL_PERMISSIONS.instanceClean)

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      let startTimeStart: string | undefined
      let startTimeEnd: string | undefined
      if (dateRange?.from) {
        startTimeStart = format(startOfDay(dateRange.from), 'yyyy-MM-dd HH:mm:ss')
        startTimeEnd = format(endOfDay(dateRange.to ?? dateRange.from), 'yyyy-MM-dd HH:mm:ss')
      }
      const params: EtlJobInstancePageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        jobId: toIdValue(jobId),
        status,
        triggerType,
        startTimeStart,
        startTimeEnd
      }
      return {
        queryKey: etlKeys.instanceList(params),
        queryFn: (signal: AbortSignal) => listEtlInstances(params, signal)
      }
    },
    [jobId, status, triggerType, dateRange]
  )

  const toggleRow = React.useCallback((id: string, checked: boolean) => {
    setSelectedIds(current => {
      const next = new Set(current)
      if (checked) next.add(id)
      else next.delete(id)
      return next
    })
  }, [])

  const toggleAll = React.useCallback((rows: EtlJobInstanceResp[], checked: boolean) => {
    setSelectedIds(current => {
      const next = new Set(current)
      for (const row of rows) {
        if (checked) next.add(row.id)
        else next.delete(row.id)
      }
      return next
    })
  }, [])

  const refresh = React.useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: etlKeys.instanceLists() })
  }, [queryClient])

  const stopMutation = useMutation({
    mutationFn: (id: string) => stopEtlInstance(id),
    onSuccess: () => {
      toast.add({ title: '实例停止请求已发送', type: 'success' })
      refresh()
    }
  })

  const rerunMutation = useMutation({
    mutationFn: (id: string) => rerunEtlInstance(id),
    onSuccess: () => {
      toast.add({ title: '实例重跑已触发', type: 'success' })
      refresh()
    }
  })

  const batchDelete = useMutation({
    mutationFn: () => batchDeleteEtlInstances([...selectedIds]),
    onSuccess: () => {
      toast.add({ title: '批量删除成功', type: 'success' })
      setSelectedIds(new Set())
      setBatchOpen(false)
      refresh()
    }
  })

  const deleteOne = useMutation({
    mutationFn: (id: string) => batchDeleteEtlInstances([id]),
    onSuccess: () => {
      toast.add({ title: '实例历史已删除', type: 'success' })
      setDeletingId(null)
      refresh()
    }
  })

  const cleanup = useMutation({
    mutationFn: () => cleanupEtlInstances(Number(retentionDays) || 30),
    onSuccess: count => {
      toast.add({ title: `已清理 ${count} 条实例历史`, type: 'success' })
      setSelectedIds(new Set())
      setCleanupOpen(false)
      refresh()
    }
  })

  const buildColumns = React.useCallback(
    (rowOffset: number): ColumnDef<DataTableFeatures, EtlJobInstanceResp>[] => {
      const pageRows = pageRowsRef.current
      const allSelected = pageRows.length > 0 && pageRows.every(row => selectedIds.has(row.id))
      const someSelected = pageRows.some(row => selectedIds.has(row.id)) && !allSelected

      const columns: ColumnDef<DataTableFeatures, EtlJobInstanceResp>[] = [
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
              aria-label={`选择实例 ${row.original.id}`}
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
          accessorKey: 'id',
          header: () => <div className="text-center">实例 ID</div>,
          cell: ({ row }) => <div className="text-center tabular-nums">{row.original.id}</div>
        },
        {
          id: 'jobName',
          header: '任务名称',
          cell: ({ row }) =>
            row.original.jobId ? (
              <button
                type="button"
                className="max-w-40 truncate text-primary hover:underline"
                onClick={() => setJobDetailId(row.original.jobId)}
              >
                {row.original.jobName || '-'}
              </button>
            ) : (
              <TextCell value={row.original.jobName} />
            )
        },
        {
          id: 'jobCode',
          header: '任务编码',
          cell: ({ row }) => <TextCell value={row.original.jobCode} className="font-mono text-xs" />
        },
        {
          accessorKey: 'engineJobId',
          header: '引擎任务 ID',
          cell: ({ row }) => (
            <TextCell value={row.original.engineJobId} className="font-mono text-xs" maxWidth="max-w-32" />
          )
        },
        {
          id: 'triggerType',
          header: () => <div className="text-center">触发方式</div>,
          cell: ({ row }) => (
            <div className="text-center text-xs">
              {ETL_TRIGGER_TYPE_LABELS[row.original.triggerType] ?? row.original.triggerType}
            </div>
          )
        },
        {
          id: 'status',
          header: () => <div className="text-center">状态</div>,
          cell: ({ row }) => (
            <div className="flex justify-center">
              <StatusBadge
                tone={STATUS_TONE[row.original.status] ?? 'neutral'}
                label={ETL_INSTANCE_STATUS_LABELS[row.original.status] ?? row.original.status}
              />
            </div>
          )
        },
        {
          accessorKey: 'sourceCount',
          header: () => <div className="text-right">源读取</div>,
          cell: ({ row }) => <div className="text-right tabular-nums">{row.original.sourceCount ?? '-'}</div>
        },
        {
          accessorKey: 'sinkCount',
          header: () => <div className="text-right">目标写入</div>,
          cell: ({ row }) => <div className="text-right tabular-nums">{row.original.sinkCount ?? '-'}</div>
        },
        {
          id: 'durationMs',
          header: () => <div className="text-center">耗时</div>,
          cell: ({ row }) => (
            <div className="text-center tabular-nums">
              {row.original.durationMs ? `${(row.original.durationMs / 1000).toFixed(1)}s` : '-'}
            </div>
          )
        },
        {
          id: 'retry',
          header: () => <div className="text-center">自动重跑</div>,
          cell: ({ row }) =>
            row.original.runtimeRetryCount ? (
              <div className="flex justify-center">
                <Badge variant="outline">第 {row.original.runtimeRetryCount} 次</Badge>
              </div>
            ) : (
              <div className="text-center text-muted-foreground">-</div>
            )
        },
        {
          accessorKey: 'startTime',
          header: '开始时间',
          cell: ({ row }) => <TextCell value={row.original.startTime} />
        },
        {
          accessorKey: 'endTime',
          header: '结束时间',
          cell: ({ row }) => <TextCell value={row.original.endTime} />
        }
      ]

      columns.push({
        id: 'actions',
        header: () => <div className="text-center">操作</div>,
        enableHiding: false,
        cell: ({ row }) => {
          const record = row.original
          const running = record.status === 'RUNNING' || record.status === 'SUBMITTING'
          const terminal = ETL_TERMINAL_INSTANCE_STATUSES.has(record.status)
          return (
            <div className="flex items-center justify-center">
              <RowActionsMenu
                primary={
                  <Button
                    variant="ghost"
                    size="icon-sm"
                    aria-label="查看详情"
                    title="查看详情"
                    onClick={() => setDetailId(record.id)}
                  >
                    <Eye />
                  </Button>
                }
                showMenu={canStop || canRerun || canDelete}
              >
                {canStop && running ? (
                  <DropdownMenuItem onClick={() => stopMutation.mutate(record.id)}>停止</DropdownMenuItem>
                ) : null}
                {canRerun ? (
                  <DropdownMenuItem onClick={() => rerunMutation.mutate(record.id)}>重跑</DropdownMenuItem>
                ) : null}
                {canDelete && terminal ? (
                  <DropdownMenuItem variant="destructive" onClick={() => setDeletingId(record.id)}>
                    <Trash2 />
                    删除
                  </DropdownMenuItem>
                ) : null}
              </RowActionsMenu>
            </div>
          )
        }
      })

      return columns
    },
    [canDelete, canRerun, canStop, rerunMutation, selectedIds, stopMutation, toggleAll, toggleRow]
  )

  const { query, table, resetPage, resetColumns } = useListTable<EtlJobInstanceResp, PageResp<EtlJobInstanceResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  pageRowsRef.current = query.data?.list ?? []

  const reset = () => {
    setJobId('')
    setStatus(undefined)
    setTriggerType(undefined)
    setDateRange(undefined)
    resetPage()
  }

  const filters = (
    <>
      <Input
        className="h-8 w-full sm:w-36"
        inputMode="numeric"
        placeholder="任务 ID"
        value={jobId}
        onChange={event => {
          setJobId(event.target.value.replace(/[^\d]/g, ''))
          resetPage()
        }}
      />
      <FilterSelect
        label="状态"
        options={STATUS_ITEMS}
        value={status ?? 'all'}
        onValueChange={value => {
          setStatus(!value || value === 'all' ? undefined : (value as EtlInstanceStatus))
          resetPage()
        }}
        className="w-full sm:w-36"
      />
      <FilterSelect
        label="触发"
        options={TRIGGER_ITEMS}
        value={triggerType ?? 'all'}
        onValueChange={value => {
          setTriggerType(!value || value === 'all' ? undefined : (value as EtlTriggerType))
          resetPage()
        }}
        className="w-full sm:w-36"
      />
      <DateRangeFilter
        value={dateRange}
        onChange={value => {
          setDateRange(value)
          resetPage()
        }}
        placeholder="开始时间范围"
        className="col-span-2 w-full sm:w-60"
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
        <>
          {canDelete && selectedIds.size > 0 ? (
            <Button
              variant="outline"
              className="gap-1 text-destructive hover:text-destructive"
              onClick={() => setBatchOpen(true)}
            >
              <Trash2 />
              批量删除 ({selectedIds.size})
            </Button>
          ) : null}
          {canClean ? (
            <Button variant="outline" className="gap-1" onClick={() => setCleanupOpen(true)}>
              <Eraser />
              清理历史
            </Button>
          ) : null}
        </>
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="实例监控"
        description="查看任务执行实例的运行状态、指标与日志，支持停止、重跑与清理历史"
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
            emptyTitle="暂无实例"
            skeletonWidths={[
              'mx-auto w-4',
              'mx-auto w-6',
              'mx-auto w-10',
              'w-28',
              'w-24',
              'w-24',
              'mx-auto w-16',
              'mx-auto w-16',
              'mx-auto w-12',
              'mx-auto w-12',
              'mx-auto w-12',
              'mx-auto w-16',
              'w-32',
              'w-32'
            ]}
          />
        </TableFillArea>
      </ListPageCard>

      <InstanceDetailDrawer
        instanceId={detailId}
        open={detailId !== null}
        onClose={() => setDetailId(null)}
        onViewJob={id => {
          setDetailId(null)
          setJobDetailId(id)
        }}
      />
      <JobDetailDrawer jobId={jobDetailId} open={jobDetailId !== null} onClose={() => setJobDetailId(null)} />

      <AlertDialog open={batchOpen} onOpenChange={setBatchOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>批量删除确认</AlertDialogTitle>
            <AlertDialogDescription>
              确定要删除选中的 {selectedIds.size} 条实例历史吗？仅已结束的实例可删，删除后不可恢复。
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={batchDelete.isPending}>取消</AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              disabled={batchDelete.isPending}
              onClick={() => batchDelete.mutate()}
            >
              {batchDelete.isPending ? <Spinner /> : null}
              删除
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <AlertDialog open={deletingId !== null} onOpenChange={next => !next && setDeletingId(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>删除实例历史</AlertDialogTitle>
            <AlertDialogDescription>删除后不可恢复，是否确定删除该实例历史？</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={deleteOne.isPending}>取消</AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              disabled={deleteOne.isPending}
              onClick={() => deletingId !== null && deleteOne.mutate(deletingId)}
            >
              {deleteOne.isPending ? <Spinner /> : null}
              删除
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <Dialog open={cleanupOpen} onOpenChange={setCleanupOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>清理实例历史</DialogTitle>
            <DialogDescription>按保留天数物理删除已结束的实例，运行中的实例不受影响。</DialogDescription>
          </DialogHeader>
          <div className="space-y-3">
            <Field>
              <FieldLabel>保留天数</FieldLabel>
              <Input
                inputMode="numeric"
                value={retentionDays}
                onChange={event => setRetentionDays(event.target.value.replace(/[^\d]/g, ''))}
              />
            </Field>
            <Alert>
              <AlertDescription>
                将物理删除「创建时间早于 {format(new Date(), 'yyyy-MM-dd HH:mm:ss')} 之前保留期」且已结束（成功 / 失败 /
                已停止 / 已取消）的实例；运行中实例不受影响，删除后不可恢复。
              </AlertDescription>
            </Alert>
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setCleanupOpen(false)} disabled={cleanup.isPending}>
              取消
            </Button>
            <Button variant="destructive" onClick={() => cleanup.mutate()} disabled={cleanup.isPending}>
              {cleanup.isPending ? <Spinner /> : null}
              清理
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  )
}
