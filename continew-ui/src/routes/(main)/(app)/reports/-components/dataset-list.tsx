import * as React from 'react'

import { keepPreviousData, useQuery } from '@tanstack/react-query'
import type { PaginationState } from '@tanstack/react-table'
import { Plus } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { TableFillArea } from '@/components/table-fill-area'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { Button } from '@/components/ui/button'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useGoviewCategories } from '@/hooks/use-goview-categories'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import {
  GOVIEW_PERMISSIONS,
  goviewKeys,
  listGoviewDatasets,
  listGoviewDatasourceOptions,
  type GoviewDatasetPageQuery,
  type GoviewDatasetResp,
  type GoviewStatus
} from '@/lib/api/goview'
import type { PageResp } from '@/lib/api/types'
import { categoryIdForSelection, GOVIEW_CATEGORY_ALL_KEY } from '@/lib/goview-category'

import { createDatasetColumns, DATASET_COLUMN_LABELS, type DatasetAction } from './dataset-columns'
import { DatasetDeleteDialog } from './dataset-delete-dialog'
import { DatasetFormDrawer } from './dataset-form-drawer'
import { GoviewCategoryTreePanel } from './goview-category-tree-panel'

const STATUS_ITEMS = [
  { value: 'all', label: '全部状态' },
  { value: '1', label: '启用' },
  { value: '2', label: '停用' }
]

/**
 * Dataset management list (menu `/reports/datasets`, component `reports/datasets/index`).
 *
 * The datasource filter and the 数据源 column both read the option page, so one query serves the
 * dropdown and the id → name projection; a dataset whose datasource fell out of that page still shows
 * its backend-joined name, or the raw id.
 */
export function DatasetList() {
  const [keyword, setKeyword] = React.useState('')
  const [datasourceId, setDatasourceId] = React.useState<string | undefined>(undefined)
  const [status, setStatus] = React.useState<GoviewStatus | undefined>(undefined)
  const [selectedCategory, setSelectedCategory] = React.useState<string>(GOVIEW_CATEGORY_ALL_KEY)
  const [formTarget, setFormTarget] = React.useState<{ dataset: GoviewDatasetResp | null } | null>(null)
  const [deletingDataset, setDeletingDataset] = React.useState<GoviewDatasetResp | null>(null)
  const { hasPermission } = usePermission()
  const fullscreen = useFullscreenTransition()
  const categories = useGoviewCategories('dataset')

  const canCreate = hasPermission(GOVIEW_PERMISSIONS.datasetCreate)
  const canUpdate = hasPermission(GOVIEW_PERMISSIONS.datasetEdit)
  const canDelete = hasPermission(GOVIEW_PERMISSIONS.datasetDelete)

  const datasourceQuery = useQuery({
    queryKey: goviewKeys.datasourceOptions(),
    queryFn: ({ signal }) => listGoviewDatasourceOptions(signal),
    staleTime: 30_000,
    placeholderData: keepPreviousData
  })

  const datasourceItems = React.useMemo(() => {
    const list = (datasourceQuery.data?.list ?? []).map(item => ({
      value: String(item.id),
      label: item.name
    }))
    return [{ value: 'all', label: '全部数据源' }, ...list]
  }, [datasourceQuery.data])

  const datasourceName = React.useCallback(
    (id: string | number) => {
      const match = datasourceQuery.data?.list.find(item => String(item.id) === String(id))
      return match ? match.name : null
    },
    [datasourceQuery.data]
  )

  const handleRowAction = React.useCallback((action: DatasetAction, dataset: GoviewDatasetResp) => {
    if (action === 'edit') {
      setFormTarget({ dataset })
      return
    }

    setDeletingDataset(dataset)
  }, [])

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: GoviewDatasetPageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        keywords: keyword || undefined,
        datasourceId,
        status,
        categoryId: categoryIdForSelection(selectedCategory)
      }
      return {
        queryKey: goviewKeys.datasetList(params),
        queryFn: (signal: AbortSignal) => listGoviewDatasets(params, signal)
      }
    },
    [keyword, datasourceId, status, selectedCategory]
  )

  const buildColumns = React.useCallback(
    (rowOffset: number) =>
      createDatasetColumns({
        rowOffset,
        datasourceName,
        categoryName: categories.categoryName,
        canUpdate,
        canDelete,
        onAction: handleRowAction
      }),
    [datasourceName, categories.categoryName, canUpdate, canDelete, handleRowAction]
  )

  const { query, table, resetPage, resetColumns } = useListTable<GoviewDatasetResp, PageResp<GoviewDatasetResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  const handleKeywordSearch = (next: string) => {
    setKeyword(next)
    resetPage()
  }

  const handleDatasourceChange = (value: string | null) => {
    setDatasourceId(!value || value === 'all' ? undefined : value)
    resetPage()
  }

  const handleStatusChange = (value: string | null) => {
    setStatus(!value || value === 'all' ? undefined : (Number(value) as GoviewStatus))
    resetPage()
  }

  const handleCategorySelect = (next: string) => {
    setSelectedCategory(next)
    resetPage()
  }

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-64"
        clearable
        placeholder="搜索数据集名称、编码"
        onSearch={handleKeywordSearch}
      />
      <FilterSelect
        label="数据源"
        options={datasourceItems}
        value={datasourceId ?? 'all'}
        onValueChange={handleDatasourceChange}
        className="w-full sm:w-44"
      />
      <FilterSelect
        label="状态"
        options={STATUS_ITEMS}
        value={status === undefined ? 'all' : String(status)}
        onValueChange={handleStatusChange}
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
      columnLabels={DATASET_COLUMN_LABELS}
      actions={
        canCreate ? (
          <Button className="w-full sm:w-auto" onClick={() => setFormTarget({ dataset: null })}>
            <Plus />
            新建数据集
          </Button>
        ) : null
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="数据集管理"
        description="维护大屏可用的受控查询：一条只读 SELECT 加命名参数"
        sidebar={
          <GoviewCategoryTreePanel
            bizType="dataset"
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
            emptyTitle="暂无数据集"
            skeletonWidths={['mx-auto w-6', 'w-32', 'w-28', 'w-28', 'w-24', 'w-24', 'w-16', 'mx-auto w-16', 'w-32']}
          />
        </TableFillArea>
      </ListPageCard>

      <DatasetFormDrawer
        dataset={formTarget?.dataset ?? null}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
      />
      <DatasetDeleteDialog
        dataset={deletingDataset}
        open={deletingDataset !== null}
        onClose={() => setDeletingDataset(null)}
      />
    </>
  )
}
