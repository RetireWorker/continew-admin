import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { ColumnDef, PaginationState } from '@tanstack/react-table'
import { Copy, Download, History, Play, Pen, Plus, RotateCcw, Trash2, Upload, Workflow } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusBadge } from '@/components/status-cell'
import { TableFillArea } from '@/components/table-fill-area'
import { TableSearch } from '@/components/table-search'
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
import { DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { toast } from '@/components/ui/toast'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import {
  batchDeleteEtlJobs,
  batchDisableEtlJobs,
  batchEnableEtlJobs,
  copyEtlJob,
  deleteEtlJob,
  disableEtlJob,
  ETL_JOB_STATUS_LABELS,
  ETL_PERMISSIONS,
  enableEtlJob,
  etlKeys,
  exportEtlJob,
  importEtlJob,
  listEtlJobCategories,
  listEtlJobs,
  triggerEtlJob,
  type EtlJobPageQuery,
  type EtlJobResp,
  type EtlJobStatus
} from '@/lib/api/etl'
import type { PageResp } from '@/lib/api/types'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { toIdValue } from '@/lib/etl/id'
import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'

import { DagDesigner } from './dag-designer'
import { JobDetailDrawer } from './job-detail-drawer'
import { JobWizardDialog } from './job-wizard-dialog'
import { PublishDialog } from './publish-dialog'
import { ScheduleDialog } from './schedule-dialog'
import { VersionsDrawer } from './versions-drawer'

const STATUS_ITEMS = [
  { value: 'all', label: '全部状态' },
  { value: 'DRAFT', label: '草稿' },
  { value: 'PUBLISHED', label: '已发布' },
  { value: 'DISABLED', label: '已停用' }
]

const SCHEDULE_LABELS: Record<string, string> = { UNBOUND: '未绑定', ENABLED: '已启用', DISABLED: '已停用' }

const COLUMN_LABELS: Record<string, string> = {
  jobCode: '任务编码',
  categoryName: '分类',
  jobMode: '模式',
  versionNo: '版本',
  status: '任务状态',
  scheduleStatus: '调度状态'
}

/** 任务管理（菜单 `/etl/job`）：列表、向导/画布编辑、发布、版本、调度、导入导出。 */
export function EtlJobList() {
  const [jobName, setJobName] = React.useState('')
  const [jobCode, setJobCode] = React.useState('')
  const [categoryId, setCategoryId] = React.useState<string | undefined>(undefined)
  const [status, setStatus] = React.useState<EtlJobStatus | undefined>(undefined)
  const [selectedIds, setSelectedIds] = React.useState<ReadonlySet<string>>(new Set())
  const [wizardTarget, setWizardTarget] = React.useState<{ id: string | number | null } | null>(null)
  const [detailId, setDetailId] = React.useState<string | number | null>(null)
  const [publishId, setPublishId] = React.useState<string | number | null>(null)
  const [versionsTarget, setVersionsTarget] = React.useState<EtlJobResp | null>(null)
  const [scheduleTarget, setScheduleTarget] = React.useState<EtlJobResp | null>(null)
  const [deleting, setDeleting] = React.useState<EtlJobResp | null>(null)
  const [designJobId, setDesignJobId] = React.useState<string | number | null>(null)
  const [batchOpen, setBatchOpen] = React.useState(false)
  const [statusLoadingId, setStatusLoadingId] = React.useState<string | null>(null)
  const { hasPermission } = usePermission()
  const queryClient = useQueryClient()
  const fullscreen = useFullscreenTransition()
  const pageRowsRef = React.useRef<EtlJobResp[]>([])

  const canList = hasPermission(ETL_PERMISSIONS.jobList)
  const canCreate = hasPermission(ETL_PERMISSIONS.jobCreate)
  const canUpdate = hasPermission(ETL_PERMISSIONS.jobUpdate)
  const canDelete = hasPermission(ETL_PERMISSIONS.jobDelete)
  const canPublish = hasPermission(ETL_PERMISSIONS.jobPublish)
  const canTrigger = hasPermission(ETL_PERMISSIONS.jobTrigger)
  const canCopy = hasPermission(ETL_PERMISSIONS.jobCopy)
  const canSchedule = hasPermission(ETL_PERMISSIONS.jobSchedule)

  const categories = useQuery({
    queryKey: etlKeys.categoryOptions(),
    queryFn: () => listEtlJobCategories({ size: 200 })
  })
  const categoryItems = React.useMemo(
    () => [
      { value: 'all', label: '全部分类' },
      ...(categories.data?.list ?? []).map(item => ({ value: String(item.id), label: item.name }))
    ],
    [categories.data]
  )

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: EtlJobPageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        jobName: jobName || undefined,
        jobCode: jobCode || undefined,
        categoryId,
        status
      }
      return {
        queryKey: etlKeys.jobList(params),
        queryFn: (signal: AbortSignal) => listEtlJobs(params, signal)
      }
    },
    [jobName, jobCode, categoryId, status]
  )

  const toggleRow = React.useCallback((id: string, checked: boolean) => {
    setSelectedIds(current => {
      const next = new Set(current)
      if (checked) next.add(id)
      else next.delete(id)
      return next
    })
  }, [])

  const toggleAll = React.useCallback((rows: EtlJobResp[], checked: boolean) => {
    setSelectedIds(current => {
      const next = new Set(current)
      for (const row of rows) {
        if (checked) next.add(String(row.id))
        else next.delete(String(row.id))
      }
      return next
    })
  }, [])

  const openEdit = React.useCallback((job: EtlJobResp) => {
    if (job.editorMode === 'DAG') {
      setDesignJobId(job.id)
      return
    }
    setWizardTarget({ id: job.id })
  }, [])

  const refresh = React.useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: etlKeys.jobLists() })
  }, [queryClient])

  const statusMutation = React.useCallback(
    async (job: EtlJobResp, next: boolean) => {
      setStatusLoadingId(String(job.id))
      try {
        if (next) await enableEtlJob(job.id)
        else await disableEtlJob(job.id)
        toast.add({ title: next ? '任务已启用' : '任务已停用', type: 'success' })
      } finally {
        setStatusLoadingId(null)
        refresh()
      }
    },
    [refresh]
  )

  const triggerMutation = useMutation({
    mutationFn: (id: string | number) => triggerEtlJob(id),
    onSuccess: () => {
      toast.add({ title: '任务已触发执行', type: 'success' })
      refresh()
    }
  })

  const copyMutation = useMutation({
    mutationFn: (id: string | number) => copyEtlJob(id),
    onSuccess: () => {
      toast.add({ title: '任务复制成功', type: 'success' })
      refresh()
    }
  })

  const buildColumns = React.useCallback(
    (rowOffset: number): ColumnDef<DataTableFeatures, EtlJobResp>[] => {
      const pageRows = pageRowsRef.current
      const allSelected = pageRows.length > 0 && pageRows.every(row => selectedIds.has(String(row.id)))
      const someSelected = pageRows.some(row => selectedIds.has(String(row.id))) && !allSelected

      const columns: ColumnDef<DataTableFeatures, EtlJobResp>[] = [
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
              aria-label={`选择 ${row.original.jobName}`}
              checked={selectedIds.has(String(row.original.id))}
              onCheckedChange={checked => toggleRow(String(row.original.id), checked === true)}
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
          accessorKey: 'jobName',
          header: '任务名称',
          cell: ({ row }) => (
            <button
              type="button"
              className="font-medium text-primary hover:underline"
              onClick={() => setDetailId(row.original.id)}
            >
              {row.original.jobName}
            </button>
          )
        },
        {
          accessorKey: 'jobCode',
          header: '任务编码',
          cell: ({ row }) => <TextCell value={row.original.jobCode} className="font-mono text-xs" />
        },
        {
          accessorKey: 'categoryName',
          header: '分类',
          cell: ({ row }) => <TextCell value={row.original.categoryName} />
        },
        {
          id: 'jobMode',
          header: () => <div className="text-center">模式</div>,
          cell: ({ row }) => (
            <div className="flex justify-center">
              <StatusBadge
                tone={row.original.jobMode === 'BATCH' ? 'info' : 'primary'}
                label={row.original.jobMode === 'BATCH' ? '批处理' : '流处理'}
              />
            </div>
          )
        },
        {
          id: 'sourceSink',
          header: '源/目标',
          cell: ({ row }) => (
            <TextCell value={`${row.original.sourceType} → ${row.original.sinkType}`} className="text-xs" />
          )
        },
        {
          accessorKey: 'versionNo',
          header: () => <div className="text-center">版本</div>,
          cell: ({ row }) => <div className="text-center tabular-nums">{row.original.versionNo ?? '-'}</div>
        },
        {
          id: 'status',
          header: () => <div className="text-center">任务状态</div>,
          cell: ({ row }) => {
            const job = row.original
            if (job.status === 'DRAFT') {
              return (
                <div className="flex justify-center">
                  <StatusBadge tone="neutral" label={ETL_JOB_STATUS_LABELS.DRAFT} />
                </div>
              )
            }
            const loading = statusLoadingId === String(job.id)
            return (
              <div className="flex items-center justify-center gap-1 text-xs">
                <Switch
                  aria-label={job.status === 'PUBLISHED' ? '停用任务' : '启用任务'}
                  checked={job.status === 'PUBLISHED'}
                  disabled={!canUpdate || loading}
                  onCheckedChange={checked => void statusMutation(job, checked === true)}
                />
                {loading ? <Spinner className="size-3" /> : null}
                <span className="text-muted-foreground">{job.status === 'PUBLISHED' ? '已发布' : '已停用'}</span>
              </div>
            )
          }
        },
        {
          id: 'scheduleStatus',
          header: () => <div className="text-center">调度状态</div>,
          cell: ({ row }) => {
            const value = row.original.scheduleStatus
            const tone = value === 'ENABLED' ? 'success' : value === 'DISABLED' ? 'danger' : 'neutral'
            return (
              <div className="flex justify-center">
                <StatusBadge tone={tone} label={SCHEDULE_LABELS[value] ?? value} />
              </div>
            )
          }
        },
        {
          accessorKey: 'createTime',
          header: '创建时间',
          cell: ({ row }) => <TextCell value={row.original.createTime} />
        }
      ]

      if (canList || canSchedule || canTrigger || canPublish || canCopy || canUpdate || canDelete) {
        columns.push({
          id: 'actions',
          header: () => <div className="text-center">操作</div>,
          enableHiding: false,
          cell: ({ row }) => {
            const job = row.original
            return (
              <div className="flex items-center justify-center">
                <RowActionsMenu
                  primary={
                    canUpdate ? (
                      <Button
                        variant="ghost"
                        size="icon-sm"
                        aria-label="修改任务"
                        title="修改任务"
                        onClick={() => openEdit(job)}
                      >
                        <Pen />
                      </Button>
                    ) : null
                  }
                >
                  {canTrigger ? (
                    <DropdownMenuItem
                      disabled={triggerMutation.isPending}
                      onClick={() => triggerMutation.mutate(job.id)}
                    >
                      <Play />
                      执行
                    </DropdownMenuItem>
                  ) : null}
                  {canPublish ? (
                    <DropdownMenuItem onClick={() => setPublishId(job.id)}>
                      <Upload />
                      发布
                    </DropdownMenuItem>
                  ) : null}
                  {canList ? (
                    <DropdownMenuItem onClick={() => setVersionsTarget(job)}>
                      <History />
                      版本历史
                    </DropdownMenuItem>
                  ) : null}
                  {canSchedule ? (
                    <DropdownMenuItem onClick={() => setScheduleTarget(job)}>
                      <Workflow />
                      调度配置
                    </DropdownMenuItem>
                  ) : null}
                  {canCopy ? (
                    <DropdownMenuItem disabled={copyMutation.isPending} onClick={() => copyMutation.mutate(job.id)}>
                      <Copy />
                      复制
                    </DropdownMenuItem>
                  ) : null}
                  {canDelete ? (
                    <>
                      <DropdownMenuSeparator />
                      <DropdownMenuItem variant="destructive" onClick={() => setDeleting(job)}>
                        <Trash2 />
                        删除
                      </DropdownMenuItem>
                    </>
                  ) : null}
                </RowActionsMenu>
              </div>
            )
          }
        })
      }

      return columns
    },
    [
      canCopy,
      canDelete,
      canList,
      canPublish,
      canSchedule,
      canTrigger,
      canUpdate,
      copyMutation,
      openEdit,
      selectedIds,
      statusLoadingId,
      statusMutation,
      toggleAll,
      toggleRow,
      triggerMutation
    ]
  )

  const { query, table, resetPage, resetColumns } = useListTable<EtlJobResp, PageResp<EtlJobResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  pageRowsRef.current = query.data?.list ?? []

  const batchDelete = useMutation({
    mutationFn: () => batchDeleteEtlJobs([...selectedIds]),
    onSuccess: () => {
      toast.add({ title: '批量删除成功', type: 'success' })
      setSelectedIds(new Set())
      setBatchOpen(false)
      refresh()
    }
  })
  const batchEnable = useMutation({
    mutationFn: () => batchEnableEtlJobs([...selectedIds]),
    onSuccess: () => {
      toast.add({ title: '批量启用成功', type: 'success' })
      setSelectedIds(new Set())
      refresh()
    }
  })
  const batchDisable = useMutation({
    mutationFn: () => batchDisableEtlJobs([...selectedIds]),
    onSuccess: () => {
      toast.add({ title: '批量停用成功', type: 'success' })
      setSelectedIds(new Set())
      refresh()
    }
  })

  const handleExport = async () => {
    if (selectedIds.size === 0) {
      toast.add({ title: '请先选择要导出的任务', type: 'warning' })
      return
    }
    try {
      const ids = [...selectedIds]
      const results = await Promise.all(ids.map(id => exportEtlJob(id)))
      const exportData = results.map((config, index) => ({ ...config, _jobId: ids[index] }))
      const blob = new Blob([JSON.stringify(exportData, null, 2)], { type: 'application/json' })
      const url = URL.createObjectURL(blob)
      const anchor = document.createElement('a')
      anchor.href = url
      anchor.download = `etl-jobs-export-${new Date().toISOString().slice(0, 10)}.json`
      anchor.click()
      URL.revokeObjectURL(url)
      toast.add({ title: `已导出 ${ids.length} 个任务配置`, type: 'success' })
    } catch {
      toast.add({ title: '导出失败', type: 'error' })
    }
  }

  const handleImport = () => {
    const input = document.createElement('input')
    input.type = 'file'
    input.accept = '.json'
    input.onchange = async event => {
      const file = (event.target as HTMLInputElement).files?.[0]
      if (!file) return
      try {
        const configs = JSON.parse(await file.text()) as Record<string, unknown>[]
        for (const config of configs) {
          delete config._jobId
          await importEtlJob(config)
        }
        toast.add({ title: `已导入 ${configs.length} 个任务配置`, type: 'success' })
        refresh()
      } catch {
        toast.add({ title: '导入失败，请检查文件格式', type: 'error' })
      }
    }
    input.click()
  }

  const reset = () => {
    setJobName('')
    setJobCode('')
    setCategoryId(undefined)
    setStatus(undefined)
    resetPage()
  }

  if (designJobId !== null) {
    return <DagDesigner jobId={designJobId} onClose={() => setDesignJobId(null)} />
  }

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-52"
        clearable
        placeholder="搜索任务名称"
        onSearch={value => {
          setJobName(value)
          resetPage()
        }}
      />
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-52"
        clearable
        placeholder="搜索任务编码"
        onSearch={value => {
          setJobCode(value)
          resetPage()
        }}
      />
      <FilterSelect
        label="分类"
        options={categoryItems}
        value={categoryId === undefined ? 'all' : String(categoryId)}
        onValueChange={value => {
          setCategoryId(toIdValue(value === 'all' ? undefined : value))
          resetPage()
        }}
        className="w-full sm:w-40"
      />
      <FilterSelect
        label="状态"
        options={STATUS_ITEMS}
        value={status ?? 'all'}
        onValueChange={value => {
          setStatus(!value || value === 'all' ? undefined : (value as EtlJobStatus))
          resetPage()
        }}
        className="w-full sm:w-32"
      />
      <Button variant="outline" size="sm" className="gap-1" onClick={reset}>
        <RotateCcw />
        重置
      </Button>
      {canUpdate && selectedIds.size > 0 ? (
        <>
          <Button variant="outline" size="sm" className="gap-1" onClick={() => batchEnable.mutate()}>
            <Play />
            批量启用 ({selectedIds.size})
          </Button>
          <Button variant="outline" size="sm" className="gap-1" onClick={() => batchDisable.mutate()}>
            批量停用 ({selectedIds.size})
          </Button>
        </>
      ) : null}
      {canDelete && selectedIds.size > 0 ? (
        <Button
          variant="outline"
          size="sm"
          className="gap-1 text-destructive hover:text-destructive"
          onClick={() => setBatchOpen(true)}
        >
          <Trash2 />
          批量删除 ({selectedIds.size})
        </Button>
      ) : null}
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
          {canList ? (
            <Button variant="outline" className="gap-1" onClick={() => void handleExport()}>
              <Download />
              导出
            </Button>
          ) : null}
          {canCreate ? (
            <Button variant="outline" className="gap-1" onClick={handleImport}>
              <Upload />
              导入
            </Button>
          ) : null}
          {canCreate ? (
            <Button className="gap-1" onClick={() => setWizardTarget({ id: null })}>
              <Plus />
              新增任务
            </Button>
          ) : null}
        </>
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="任务管理"
        description="管理 SeaTunnel 同步任务，支持向导配置、可视化 DAG 设计、发布与调度"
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
            emptyTitle="暂无任务"
            skeletonWidths={[
              'mx-auto w-4',
              'mx-auto w-6',
              'w-32',
              'w-24',
              'w-20',
              'mx-auto w-14',
              'w-28',
              'mx-auto w-8',
              'mx-auto w-16',
              'mx-auto w-16',
              'w-32'
            ]}
          />
        </TableFillArea>
      </ListPageCard>

      <JobWizardDialog
        jobId={wizardTarget?.id ?? null}
        open={wizardTarget !== null}
        onClose={() => setWizardTarget(null)}
        onOpenDesigner={id => setDesignJobId(id)}
      />
      <JobDetailDrawer jobId={detailId} open={detailId !== null} onClose={() => setDetailId(null)} />
      <PublishDialog jobId={publishId} open={publishId !== null} onClose={() => setPublishId(null)} />
      <VersionsDrawer
        jobId={versionsTarget?.id ?? null}
        currentVersionNo={versionsTarget?.versionNo}
        open={versionsTarget !== null}
        onClose={() => setVersionsTarget(null)}
        onRolledBack={refresh}
      />
      <ScheduleDialog job={scheduleTarget} open={scheduleTarget !== null} onClose={() => setScheduleTarget(null)} />

      <DeleteJobDialog job={deleting} onClose={() => setDeleting(null)} onDeleted={refresh} />

      <AlertDialog open={batchOpen} onOpenChange={setBatchOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>批量删除确认</AlertDialogTitle>
            <AlertDialogDescription>
              确定要删除选中的 {selectedIds.size} 个任务吗？删除后不可恢复。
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
    </>
  )
}

function DeleteJobDialog({
  job,
  onClose,
  onDeleted
}: {
  readonly job: EtlJobResp | null
  readonly onClose: () => void
  readonly onDeleted: () => void
}) {
  const shown = useLastRecord(job)
  return (
    <DeleteConfirmDialog
      open={job !== null}
      onClose={onClose}
      title="删除任务"
      description={shown ? `是否确定删除任务「${shown.jobName}」？删除后不可恢复。` : '是否确定删除该任务？'}
      disabled={!job}
      action={async () => {
        if (job) {
          await deleteEtlJob(job.id)
          onDeleted()
        }
      }}
    />
  )
}
