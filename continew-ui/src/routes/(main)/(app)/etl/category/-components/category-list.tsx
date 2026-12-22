import * as React from 'react'

import type { ColumnDef, PaginationState } from '@tanstack/react-table'
import { Pen, Plus, Trash2 } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TableFillArea } from '@/components/table-fill-area'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { TextCell } from '@/components/text-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import {
  deleteEtlJobCategory,
  ETL_PERMISSIONS,
  etlKeys,
  listEtlJobCategories,
  type DisEnableStatus,
  type EtlJobCategoryPageQuery,
  type EtlJobCategoryResp
} from '@/lib/api/etl'
import type { PageResp } from '@/lib/api/types'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { EtlCategoryFormDialog } from './category-form-dialog'
import { EtlCategoryDeleteDialog } from './category-delete-dialog'

const STATUS_ITEMS = [
  { value: 'all', label: '全部状态' },
  { value: '1', label: '启用' },
  { value: '2', label: '禁用' }
]

const CATEGORY_COLUMN_LABELS: Record<string, string> = {
  code: '编码',
  sort: '排序',
  status: '状态',
  remark: '备注'
}

/** 任务分类列表（菜单 `/etl/category`），分类供任务表单选择。 */
export function EtlCategoryList() {
  const [keyword, setKeyword] = React.useState('')
  const [status, setStatus] = React.useState<DisEnableStatus | undefined>(undefined)
  const [formTarget, setFormTarget] = React.useState<{ id: number | null } | null>(null)
  const [deleting, setDeleting] = React.useState<EtlJobCategoryResp | null>(null)
  const { hasPermission } = usePermission()
  const fullscreen = useFullscreenTransition()

  const canCreate = hasPermission(ETL_PERMISSIONS.categoryCreate)
  const canUpdate = hasPermission(ETL_PERMISSIONS.categoryUpdate)
  const canDelete = hasPermission(ETL_PERMISSIONS.categoryDelete)

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: EtlJobCategoryPageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        name: keyword || undefined,
        status
      }
      return {
        queryKey: etlKeys.categoryList(params),
        queryFn: (signal: AbortSignal) => listEtlJobCategories(params, signal)
      }
    },
    [keyword, status]
  )

  const buildColumns = React.useCallback(
    (rowOffset: number): ColumnDef<DataTableFeatures, EtlJobCategoryResp>[] => {
      const columns: ColumnDef<DataTableFeatures, EtlJobCategoryResp>[] = [
        {
          id: 'index',
          header: '序号',
          enableHiding: false,
          cell: ({ row }) => <div className="tabular-nums">{rowOffset + row.index + 1}</div>
        },
        {
          accessorKey: 'name',
          header: '分类名称',
          cell: ({ row }) => <TextCell value={row.original.name} className="font-medium" />
        },
        {
          accessorKey: 'code',
          header: '编码',
          cell: ({ row }) => <TextCell value={row.original.code} className="font-mono text-xs" />
        },
        {
          accessorKey: 'sort',
          header: '排序',
          cell: ({ row }) => <div className="tabular-nums">{row.original.sort}</div>
        },
        {
          id: 'status',
          header: '状态',
          cell: ({ row }) => <StatusCell status={row.original.status} />
        },
        {
          accessorKey: 'remark',
          header: '备注',
          cell: ({ row }) => <TextCell value={row.original.remark} maxWidth="max-w-64" />
        },
        {
          accessorKey: 'createTime',
          header: '创建时间',
          cell: ({ row }) => <TextCell value={row.original.createTime} />
        }
      ]

      if (canUpdate || canDelete) {
        columns.push({
          id: 'actions',
          header: () => <div className="text-center">操作</div>,
          enableHiding: false,
          cell: ({ row }) => (
            <div className="flex items-center justify-center">
              <RowActionsMenu
                showMenu={canDelete}
                primary={
                  canUpdate ? (
                    <Button
                      variant="ghost"
                      size="icon-sm"
                      aria-label="修改分类"
                      title="修改分类"
                      onClick={() => setFormTarget({ id: row.original.id })}
                    >
                      <Pen />
                    </Button>
                  ) : null
                }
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
    [canDelete, canUpdate]
  )

  const { query, table, resetPage, resetColumns } = useListTable<EtlJobCategoryResp, PageResp<EtlJobCategoryResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-64"
        clearable
        placeholder="搜索分类名称"
        onSearch={value => {
          setKeyword(value)
          resetPage()
        }}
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
      columnLabels={CATEGORY_COLUMN_LABELS}
      actions={
        canCreate ? (
          <Button className="w-full sm:w-auto" onClick={() => setFormTarget({ id: null })}>
            <Plus />
            新增分类
          </Button>
        ) : null
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="分类管理"
        description="维护 ETL 任务的分类，供任务列表筛选与任务表单选择"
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
            emptyTitle="暂无分类"
            skeletonWidths={['mx-auto w-6', 'w-32', 'w-24', 'mx-auto w-12', 'mx-auto w-16', 'w-40', 'w-36']}
          />
        </TableFillArea>
      </ListPageCard>

      <EtlCategoryFormDialog
        categoryId={formTarget?.id ?? null}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
      />
      <EtlCategoryDeleteDialog
        category={deleting}
        open={deleting !== null}
        onClose={() => setDeleting(null)}
        onDelete={deleteEtlJobCategory}
      />
    </>
  )
}
