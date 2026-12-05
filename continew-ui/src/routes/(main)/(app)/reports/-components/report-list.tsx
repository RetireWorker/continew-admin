import * as React from 'react'

import type { PaginationState } from '@tanstack/react-table'
import { useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'

import { Plus } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { ListPageCard } from '@/components/list-page-card'
import { TableFillArea } from '@/components/table-fill-area'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { Button } from '@/components/ui/button'
import { toast } from '@/components/ui/toast'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useGoviewCategories } from '@/hooks/use-goview-categories'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import {
  GOVIEW_PERMISSIONS,
  goviewKeys,
  listGoviewProjects,
  publishGoviewProject,
  type GoviewProjectPageQuery,
  type GoviewProjectResp,
  unpublishGoviewProject
} from '@/lib/api/goview'
import type { PageResp } from '@/lib/api/types'
import { buildGoviewPreviewUrl } from '@/lib/goview-bridge'
import { categoryIdForSelection, GOVIEW_CATEGORY_ALL_KEY } from '@/lib/goview-category'

import { GoviewCategoryTreePanel } from './goview-category-tree-panel'
import { type ReportAction, createReportColumns } from './report-columns'
import { ReportCreateDialog } from './report-create-dialog'
import { ReportDeleteDialog } from './report-delete-dialog'
import { ReportFormDrawer } from './report-form-drawer'

/** Opens the published snapshot in a new tab without navigating the list away. */
export function openReportPreview(projectId: GoviewProjectResp['id']) {
  window.open(buildGoviewPreviewUrl(String(projectId)), '_blank', 'noopener,noreferrer')
}

/**
 * Report list: server-side paging plus the host-side publish/unpublish and delete actions.
 *
 * Design navigates to its own screen and preview opens one in a new tab (each mounts a `GoviewFrame`)
 * rather than opening the designer here: a frame inside a table page would be torn down by every
 * filter or page change, and the unsaved-work guard belongs to the frame's own lifecycle. Opening
 * the preview separately also keeps this list's filters, page and scroll position intact.
 */
export function ReportList() {
  const [keyword, setKeyword] = React.useState('')
  const [selectedCategory, setSelectedCategory] = React.useState<string>(GOVIEW_CATEGORY_ALL_KEY)
  const [createOpen, setCreateOpen] = React.useState(false)
  const [editingProject, setEditingProject] = React.useState<GoviewProjectResp | null>(null)
  const [deletingProject, setDeletingProject] = React.useState<GoviewProjectResp | null>(null)
  // The row whose state change is in flight. One at a time: a second click while a publish is
  // running would otherwise race the `state` the next click reads from stale row data.
  const [pendingProject, setPendingProject] = React.useState<GoviewProjectResp | null>(null)
  const { hasPermission } = usePermission()
  const fullscreen = useFullscreenTransition()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const categories = useGoviewCategories('report')

  const canCreate = hasPermission(GOVIEW_PERMISSIONS.create)
  const canDesign = hasPermission(GOVIEW_PERMISSIONS.design)
  const canView = hasPermission(GOVIEW_PERMISSIONS.view)
  const canPublish = hasPermission(GOVIEW_PERMISSIONS.publish)
  const canDelete = hasPermission(GOVIEW_PERMISSIONS.delete)

  // A plain handler rather than `useMutation`: that hook returns a fresh object every render, which
  // would rebuild the column array (and re-parse the table) on every render.
  const handlePublish = React.useCallback(
    async (project: GoviewProjectResp, action: 'publish' | 'republish' | 'unpublish') => {
      setPendingProject(project)

      try {
        if (action === 'unpublish') {
          await unpublishGoviewProject(project.id)
        } else {
          await publishGoviewProject(project.id)
        }

        toast.add({
          title: action === 'unpublish' ? '已取消发布' : action === 'republish' ? '发布已更新' : '发布成功',
          type: 'success'
        })
        // The published snapshot version changes too, so every cached page of the list is stale.
        void queryClient.invalidateQueries({ queryKey: goviewKeys.lists() })
      } catch {
        // The HTTP layer already toasted the failure; the row keeps its previous state.
      } finally {
        setPendingProject(null)
      }
    },
    [queryClient]
  )

  const handleRowAction = React.useCallback(
    (action: ReportAction, project: GoviewProjectResp) => {
      if (action === 'design') {
        void navigate({ to: '/reports/design', search: { reportId: String(project.id) } })
        return
      }

      if (action === 'edit') {
        setEditingProject(project)
        return
      }

      if (action === 'preview') {
        openReportPreview(project.id)
        return
      }

      if (action === 'delete') {
        setDeletingProject(project)
        return
      }

      if (action === 'publish' || action === 'republish' || action === 'unpublish') {
        void handlePublish(project, action)
      }
    },
    [handlePublish, navigate]
  )

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: GoviewProjectPageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        keywords: keyword || undefined,
        categoryId: categoryIdForSelection(selectedCategory)
      }
      return {
        queryKey: goviewKeys.list(params),
        queryFn: (signal: AbortSignal) => listGoviewProjects(params, signal)
      }
    },
    [keyword, selectedCategory]
  )

  const buildColumns = React.useCallback(
    (rowOffset: number) =>
      createReportColumns({
        rowOffset,
        canDesign,
        canView,
        canPublish,
        canDelete,
        categoryName: categories.categoryName,
        isMutating: pendingProject !== null,
        onAction: handleRowAction
      }),
    [canDelete, canDesign, canPublish, canView, categories.categoryName, handleRowAction, pendingProject]
  )

  const { query, table, resetPage, resetColumns } = useListTable<GoviewProjectResp, PageResp<GoviewProjectResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  const handleSearch = (next: string) => {
    setKeyword(next)
    resetPage()
  }

  const handleCategorySelect = (next: string) => {
    setSelectedCategory(next)
    resetPage()
  }

  const filters = (
    <TableSearch
      className="col-span-2 h-8 w-full sm:w-64"
      clearable
      placeholder="搜索报表名称、备注"
      onSearch={handleSearch}
    />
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
      actions={
        canCreate ? (
          <Button className="w-full sm:w-auto" onClick={() => setCreateOpen(true)}>
            <Plus />
            新建报表
          </Button>
        ) : null
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="报表列表"
        description="管理 GoView 大屏报表的设计、发布与访问"
        sidebar={
          <GoviewCategoryTreePanel
            bizType="report"
            categories={categories.categories}
            isPending={categories.query.isPending}
            isError={categories.query.isError}
            selectedKey={selectedCategory}
            onSelect={handleCategorySelect}
            onRetry={() => void categories.query.refetch()}
            onCategoryRemoved={id => {
              if (selectedCategory === id) {
                setSelectedCategory(GOVIEW_CATEGORY_ALL_KEY)
                resetPage()
              }
            }}
          />
        }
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
            skeletonWidths={['mx-auto w-6', 'w-40', 'w-24', 'w-20', 'w-32', 'mx-auto size-14', 'mx-auto w-16']}
          />
        </TableFillArea>
      </ListPageCard>

      <ReportDeleteDialog
        project={deletingProject}
        open={deletingProject !== null}
        onClose={() => setDeletingProject(null)}
      />
      <ReportCreateDialog open={createOpen} onClose={() => setCreateOpen(false)} />
      <ReportFormDrawer
        project={editingProject}
        open={editingProject !== null}
        onClose={() => setEditingProject(null)}
      />
    </>
  )
}
