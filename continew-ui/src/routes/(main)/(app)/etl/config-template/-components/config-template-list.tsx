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
  deleteEtlConfigTemplate,
  ETL_PERMISSIONS,
  etlKeys,
  listEtlConfigTemplates,
  type DisEnableStatus,
  type EtlConfigTemplatePageQuery,
  type EtlConfigTemplateResp
} from '@/lib/api/etl'
import type { PageResp } from '@/lib/api/types'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { EtlConfigTemplateDeleteDialog } from './config-template-delete-dialog'
import { EtlConfigTemplateFormDialog } from './config-template-form-dialog'

const SYNC_MODE_ITEMS = [
  { value: 'all', label: '全部同步模式' },
  { value: 'FULL', label: 'FULL（全量）' },
  { value: 'INCREMENTAL', label: 'INCREMENTAL（增量）' },
  { value: 'UPSERT', label: 'UPSERT（插入更新）' },
  { value: 'CUSTOM_SQL', label: 'CUSTOM_SQL（自定义SQL）' },
  { value: 'CDC', label: 'CDC（实时捕获）' }
]

const STATUS_ITEMS = [
  { value: 'all', label: '全部状态' },
  { value: '1', label: '启用' },
  { value: '2', label: '禁用' }
]

const TEMPLATE_COLUMN_LABELS: Record<string, string> = {
  code: '编码',
  sourceType: '源连接器',
  sinkType: '目标连接器',
  syncMode: '同步模式',
  description: '描述',
  sort: '排序',
  status: '状态'
}

/** 配置模板列表（菜单 `/etl/config-template`）。 */
export function EtlConfigTemplateList() {
  const [keyword, setKeyword] = React.useState('')
  const [syncMode, setSyncMode] = React.useState<string | undefined>(undefined)
  const [status, setStatus] = React.useState<DisEnableStatus | undefined>(undefined)
  const [formTarget, setFormTarget] = React.useState<{ id: string | null } | null>(null)
  const [deleting, setDeleting] = React.useState<EtlConfigTemplateResp | null>(null)
  const { hasPermission } = usePermission()
  const fullscreen = useFullscreenTransition()

  const canCreate = hasPermission(ETL_PERMISSIONS.templateCreate)
  const canUpdate = hasPermission(ETL_PERMISSIONS.templateUpdate)
  const canDelete = hasPermission(ETL_PERMISSIONS.templateDelete)

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: EtlConfigTemplatePageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        name: keyword || undefined,
        syncMode,
        status
      }
      return {
        queryKey: etlKeys.templateList(params),
        queryFn: (signal: AbortSignal) => listEtlConfigTemplates(params, signal)
      }
    },
    [keyword, status, syncMode]
  )

  const buildColumns = React.useCallback(
    (rowOffset: number): ColumnDef<DataTableFeatures, EtlConfigTemplateResp>[] => {
      const columns: ColumnDef<DataTableFeatures, EtlConfigTemplateResp>[] = [
        {
          id: 'index',
          header: '序号',
          enableHiding: false,
          cell: ({ row }) => <div className="tabular-nums">{rowOffset + row.index + 1}</div>
        },
        {
          accessorKey: 'name',
          header: '模板名称',
          cell: ({ row }) => <TextCell value={row.original.name} className="font-medium" />
        },
        {
          accessorKey: 'code',
          header: '编码',
          cell: ({ row }) => <TextCell value={row.original.code} className="font-mono text-xs" />
        },
        {
          accessorKey: 'sourceType',
          header: '源连接器',
          cell: ({ row }) => <TextCell value={row.original.sourceType} maxWidth="max-w-32" />
        },
        {
          accessorKey: 'sinkType',
          header: '目标连接器',
          cell: ({ row }) => <TextCell value={row.original.sinkType} maxWidth="max-w-32" />
        },
        {
          accessorKey: 'syncMode',
          header: '同步模式',
          cell: ({ row }) => <TextCell value={row.original.syncMode} />
        },
        {
          accessorKey: 'description',
          header: '描述',
          cell: ({ row }) => <TextCell value={row.original.description} maxWidth="max-w-64" />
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
                      aria-label="修改模板"
                      title="修改模板"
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

  const { query, table, resetPage, resetColumns } = useListTable<
    EtlConfigTemplateResp,
    PageResp<EtlConfigTemplateResp>
  >({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-64"
        clearable
        placeholder="搜索模板名称"
        onSearch={value => {
          setKeyword(value)
          resetPage()
        }}
      />
      <FilterSelect
        label="同步模式"
        options={SYNC_MODE_ITEMS}
        value={syncMode ?? 'all'}
        onValueChange={value => {
          setSyncMode(!value || value === 'all' ? undefined : value)
          resetPage()
        }}
        className="w-full sm:w-44"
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
      columnLabels={TEMPLATE_COLUMN_LABELS}
      actions={
        canCreate ? (
          <Button className="w-full sm:w-auto" onClick={() => setFormTarget({ id: null })}>
            <Plus />
            新增模板
          </Button>
        ) : null
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="配置模板"
        description="维护 SeaTunnel 配置模板，任务高级配置步骤可按连接器类型套用"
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
            emptyTitle="暂无配置模板"
            skeletonWidths={[
              'mx-auto w-6',
              'w-32',
              'w-24',
              'w-24',
              'w-24',
              'w-24',
              'w-40',
              'mx-auto w-12',
              'mx-auto w-16'
            ]}
          />
        </TableFillArea>
      </ListPageCard>

      <EtlConfigTemplateFormDialog
        templateId={formTarget?.id ?? null}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
      />
      <EtlConfigTemplateDeleteDialog
        template={deleting}
        open={deleting !== null}
        onClose={() => setDeleting(null)}
        onDelete={deleteEtlConfigTemplate}
      />
    </>
  )
}
