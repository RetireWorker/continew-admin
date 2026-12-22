import * as React from 'react'

import { useMutation, useQueryClient } from '@tanstack/react-query'
import type { ColumnDef, PaginationState } from '@tanstack/react-table'
import { Copy, Pen, Plus, RotateCcw, Trash2, Zap } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { RowActionsMenu } from '@/components/row-actions-menu'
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
import { DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { toast } from '@/components/ui/toast'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import {
  batchDeleteEtlDatasources,
  copyEtlDatasource,
  ETL_DB_TYPE_OPTIONS,
  ETL_PERMISSIONS,
  etlKeys,
  listEtlDatasources,
  testEtlDatasource,
  updateEtlDatasourceStatus,
  type DisEnableStatus,
  type EtlDataSourcePageQuery,
  type EtlDataSourceResp,
  type EtlDbType
} from '@/lib/api/etl'
import type { PageResp } from '@/lib/api/types'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { EtlDatasourceDeleteDialog } from './datasource-delete-dialog'
import { EtlDatasourceFormDialog } from './datasource-form-dialog'

const DB_TYPE_ITEMS = [{ value: 'all', label: '全部库型' }].concat(
  ETL_DB_TYPE_OPTIONS.map(option => ({ value: option.value, label: option.label }))
)

const STATUS_ITEMS = [
  { value: 'all', label: '全部状态' },
  { value: '1', label: '启用' },
  { value: '2', label: '禁用' }
]

const DB_TYPE_LABEL = new Map(ETL_DB_TYPE_OPTIONS.map(option => [option.value, option.label]))

const COLUMN_LABELS: Record<string, string> = {
  code: '编码',
  dbType: '数据库类型',
  host: '主机',
  port: '端口',
  databaseName: '数据库',
  status: '状态',
  remark: '备注'
}

/** 数据源管理（菜单 `/etl/datasource`）；支持筛选、启停、测试连接、复制、批量删除。 */
export function EtlDatasourceList() {
  const [name, setName] = React.useState('')
  const [code, setCode] = React.useState('')
  const [dbType, setDbType] = React.useState<EtlDbType | undefined>(undefined)
  const [status, setStatus] = React.useState<DisEnableStatus | undefined>(undefined)
  const [selectedIds, setSelectedIds] = React.useState<ReadonlySet<number>>(new Set())
  const [formTarget, setFormTarget] = React.useState<{ id: number | null; copyFromId?: number | null } | null>(null)
  const [deleting, setDeleting] = React.useState<EtlDataSourceResp | null>(null)
  const [batchConfirmOpen, setBatchConfirmOpen] = React.useState(false)
  const [statusLoadingId, setStatusLoadingId] = React.useState<number | null>(null)
  const [testingId, setTestingId] = React.useState<number | null>(null)
  const { hasPermission } = usePermission()
  const queryClient = useQueryClient()
  const fullscreen = useFullscreenTransition()
  const pageRowsRef = React.useRef<EtlDataSourceResp[]>([])

  const canCreate = hasPermission(ETL_PERMISSIONS.datasourceCreate)
  const canUpdate = hasPermission(ETL_PERMISSIONS.datasourceUpdate)
  const canDelete = hasPermission(ETL_PERMISSIONS.datasourceDelete)
  const canTest = hasPermission(ETL_PERMISSIONS.datasourceTest)

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: EtlDataSourcePageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        name: name || undefined,
        code: code || undefined,
        dbType,
        status
      }
      return {
        queryKey: etlKeys.datasourceList(params),
        queryFn: (signal: AbortSignal) => listEtlDatasources(params, signal)
      }
    },
    [name, code, dbType, status]
  )

  const toggleRow = React.useCallback((id: number, checked: boolean) => {
    setSelectedIds(current => {
      const next = new Set(current)
      if (checked) next.add(id)
      else next.delete(id)
      return next
    })
  }, [])

  const toggleAll = React.useCallback((rows: EtlDataSourceResp[], checked: boolean) => {
    setSelectedIds(current => {
      const next = new Set(current)
      for (const row of rows) {
        if (checked) next.add(row.id)
        else next.delete(row.id)
      }
      return next
    })
  }, [])

  const handleTest = React.useCallback(async (record: EtlDataSourceResp) => {
    setTestingId(record.id)
    try {
      const result = await testEtlDatasource(record.id)
      toast.add({
        title: result.success ? (result.message ?? '连接测试成功') : (result.message ?? '连接测试失败'),
        type: result.success ? 'success' : 'error'
      })
    } finally {
      setTestingId(null)
    }
  }, [])

  const copyMutation = useMutation({
    mutationFn: (id: number) => copyEtlDatasource(id),
    onSuccess: () => {
      toast.add({ title: '数据源复制成功', type: 'success' })
      void queryClient.invalidateQueries({ queryKey: etlKeys.datasourceLists() })
    }
  })

  const toggleStatus = React.useCallback(
    async (record: EtlDataSourceResp, next: DisEnableStatus) => {
      setStatusLoadingId(record.id)
      try {
        await updateEtlDatasourceStatus(record.id, next)
        toast.add({ title: next === 1 ? '已启用' : '已禁用', type: 'success' })
      } finally {
        setStatusLoadingId(null)
        void queryClient.invalidateQueries({ queryKey: etlKeys.datasourceLists() })
      }
    },
    [queryClient]
  )

  const buildColumns = React.useCallback(
    (rowOffset: number): ColumnDef<DataTableFeatures, EtlDataSourceResp>[] => {
      const pageRows = pageRowsRef.current
      const allSelected = pageRows.length > 0 && pageRows.every(row => selectedIds.has(row.id))
      const someSelected = pageRows.some(row => selectedIds.has(row.id)) && !allSelected

      const columns: ColumnDef<DataTableFeatures, EtlDataSourceResp>[] = [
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
              aria-label={`选择 ${row.original.name}`}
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
          accessorKey: 'name',
          header: '数据源名称',
          cell: ({ row }) => <TextCell value={row.original.name} className="font-medium" />
        },
        {
          accessorKey: 'code',
          header: '编码',
          cell: ({ row }) => <TextCell value={row.original.code} className="font-mono text-xs" />
        },
        {
          id: 'dbType',
          header: '数据库类型',
          cell: ({ row }) => <TextCell value={DB_TYPE_LABEL.get(row.original.dbType) ?? row.original.dbType} />
        },
        {
          accessorKey: 'host',
          header: '主机',
          cell: ({ row }) => <TextCell value={row.original.host} className="font-mono text-xs" />
        },
        {
          accessorKey: 'port',
          header: '端口',
          cell: ({ row }) => <div className="tabular-nums">{row.original.port ?? '-'}</div>
        },
        {
          accessorKey: 'databaseName',
          header: '数据库',
          cell: ({ row }) => <TextCell value={row.original.databaseName} />
        },
        {
          id: 'status',
          header: () => <div className="text-center">状态</div>,
          cell: ({ row }) => {
            const record = row.original
            const loading = statusLoadingId === record.id
            return (
              <div className="flex items-center justify-center">
                <Switch
                  aria-label={record.status === 1 ? '禁用数据源' : '启用数据源'}
                  checked={record.status === 1}
                  disabled={!canUpdate || loading}
                  onCheckedChange={checked => void toggleStatus(record, checked === true ? 1 : 2)}
                />
                {loading ? <Spinner className="ml-1 size-3" /> : null}
              </div>
            )
          }
        },
        {
          accessorKey: 'remark',
          header: '备注',
          cell: ({ row }) => <TextCell value={row.original.remark} maxWidth="max-w-56" />
        },
        {
          accessorKey: 'createTime',
          header: '创建时间',
          cell: ({ row }) => <TextCell value={row.original.createTime} />
        }
      ]

      if (canTest || canCreate || canUpdate || canDelete) {
        columns.push({
          id: 'actions',
          header: () => <div className="text-center">操作</div>,
          enableHiding: false,
          cell: ({ row }) => (
            <div className="flex items-center justify-center">
              <RowActionsMenu
                primary={
                  canUpdate ? (
                    <Button
                      variant="ghost"
                      size="icon-sm"
                      aria-label="修改数据源"
                      title="修改数据源"
                      onClick={() => setFormTarget({ id: row.original.id })}
                    >
                      <Pen />
                    </Button>
                  ) : null
                }
              >
                {canTest ? (
                  <DropdownMenuItem
                    disabled={testingId === row.original.id}
                    onClick={() => void handleTest(row.original)}
                  >
                    <Zap />
                    测试连接
                  </DropdownMenuItem>
                ) : null}
                {canCreate ? (
                  <DropdownMenuItem onClick={() => copyMutation.mutate(row.original.id)}>
                    <Copy />
                    复制
                  </DropdownMenuItem>
                ) : null}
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
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [
      canCreate,
      canDelete,
      canTest,
      canUpdate,
      copyMutation,
      handleTest,
      selectedIds,
      statusLoadingId,
      testingId,
      toggleAll,
      toggleRow,
      toggleStatus
    ]
  )

  const { query, table, resetPage, resetColumns } = useListTable<EtlDataSourceResp, PageResp<EtlDataSourceResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  pageRowsRef.current = query.data?.list ?? []

  const batchDeleteMutation = useMutation({
    mutationFn: (ids: number[]) => batchDeleteEtlDatasources(ids),
    onSuccess: () => {
      toast.add({ title: '批量删除成功', type: 'success' })
      setSelectedIds(new Set())
      setBatchConfirmOpen(false)
      void queryClient.invalidateQueries({ queryKey: etlKeys.datasourceLists() })
    }
  })

  const reset = () => {
    setName('')
    setCode('')
    setDbType(undefined)
    setStatus(undefined)
    resetPage()
  }

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-52"
        clearable
        placeholder="搜索数据源名称"
        onSearch={value => {
          setName(value)
          resetPage()
        }}
      />
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-52"
        clearable
        placeholder="搜索数据源编码"
        onSearch={value => {
          setCode(value)
          resetPage()
        }}
      />
      <FilterSelect
        label="库型"
        options={DB_TYPE_ITEMS}
        value={dbType ?? 'all'}
        onValueChange={value => {
          setDbType(!value || value === 'all' ? undefined : (value as EtlDbType))
          resetPage()
        }}
        className="w-full sm:w-36"
      />
      <FilterSelect
        label="状态"
        options={STATUS_ITEMS}
        value={status === undefined ? 'all' : String(status)}
        onValueChange={value => {
          setStatus(!value || value === 'all' ? undefined : (Number(value) as DisEnableStatus))
          resetPage()
        }}
        className="w-full sm:w-32"
      />
      <Button variant="outline" size="sm" className="gap-1" onClick={reset}>
        <RotateCcw />
        重置
      </Button>
      {canDelete && selectedIds.size > 0 ? (
        <Button
          variant="outline"
          size="sm"
          className="gap-1 text-destructive hover:text-destructive"
          onClick={() => setBatchConfirmOpen(true)}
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
        canCreate ? (
          <Button className="w-full sm:w-auto" onClick={() => setFormTarget({ id: null })}>
            <Plus />
            新增数据源
          </Button>
        ) : null
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="数据源"
        description="维护 ETL 任务的源与目标连接数据源，支持连接测试与启停"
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
            emptyTitle="暂无数据源"
            skeletonWidths={[
              'mx-auto w-4',
              'mx-auto w-6',
              'w-32',
              'w-20',
              'w-24',
              'w-28',
              'mx-auto w-12',
              'w-24',
              'mx-auto w-12',
              'w-32',
              'w-32'
            ]}
          />
        </TableFillArea>
      </ListPageCard>

      <EtlDatasourceFormDialog
        datasourceId={formTarget?.id ?? null}
        copyFromId={formTarget?.copyFromId ?? null}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
      />
      <EtlDatasourceDeleteDialog datasource={deleting} open={deleting !== null} onClose={() => setDeleting(null)} />

      <AlertDialog open={batchConfirmOpen} onOpenChange={setBatchConfirmOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>批量删除确认</AlertDialogTitle>
            <AlertDialogDescription>
              确定要删除选中的 {selectedIds.size} 个数据源吗？删除后不可恢复（被任务引用的数据源会删除失败）。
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
