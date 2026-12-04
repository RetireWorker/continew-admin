import * as React from 'react'

import type { PaginationState } from '@tanstack/react-table'
import { Plus } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { TableFillArea } from '@/components/table-fill-area'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { Button } from '@/components/ui/button'
import { toast } from '@/components/ui/toast'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import {
  GOVIEW_DB_TYPE_OPTIONS,
  GOVIEW_PERMISSIONS,
  goviewKeys,
  listGoviewDatasources,
  runGoviewTestConnection,
  type GoviewDatasourcePageQuery,
  type GoviewDatasourceReq,
  type GoviewDatasourceResp,
  type GoviewDbType,
  type GoviewStatus
} from '@/lib/api/goview'
import type { PageResp } from '@/lib/api/types'

import { createDatasourceColumns, type DatasourceAction } from './datasource-columns'
import { DatasourceDeleteDialog } from './datasource-delete-dialog'
import { DatasourceFormDialog } from './datasource-form-dialog'

const DB_TYPE_ITEMS = [{ value: 'all', label: '全部库型' }].concat(
  GOVIEW_DB_TYPE_OPTIONS.map(option => ({ value: option.value, label: option.label }))
)

const STATUS_ITEMS = [
  { value: 'all', label: '全部状态' },
  { value: '1', label: '启用' },
  { value: '2', label: '停用' }
]

/** The column labels the toolbar's hide menu needs, since these headers render nodes. */
export const DATASOURCE_COLUMN_LABELS: Record<string, string> = {
  dbType: '库型',
  status: '状态'
}

/**
 * Builds the 测试连接 body from a stored row.
 *
 * A row never carries the password, so it is omitted and `datasourceId` lets the server reuse the
 * stored one; the rest is sent as-is, so the test exercises exactly what is saved.
 */
export function toTestReqFromRow(
  datasource: GoviewDatasourceResp
): GoviewDatasourceReq & { datasourceId: string | number } {
  return {
    datasourceId: datasource.id,
    name: datasource.name,
    code: datasource.code,
    dbType: datasource.dbType,
    jdbcUrl: datasource.jdbcUrl,
    username: datasource.username,
    poolSize: datasource.poolSize,
    queryTimeout: datasource.queryTimeout,
    status: datasource.status,
    remarks: datasource.remarks ?? null
  }
}

/**
 * Datasource management list (menu `/reports/datasources`, component `reports/datasources/index`).
 *
 * A row's 测试连接 opens a real connection and can take 5s, so only one runs at a time. Failure
 * reasons come from the backend message and reach the user through the HTTP layer's toast.
 */
export function DatasourceList() {
  const [keyword, setKeyword] = React.useState('')
  const [dbType, setDbType] = React.useState<GoviewDbType | undefined>(undefined)
  const [status, setStatus] = React.useState<GoviewStatus | undefined>(undefined)
  // One state per overlay: a null value means it is closed, so "which record" and "is it open" can
  // never drift apart. The form target holds an object, because a null row there means 新增.
  const [formTarget, setFormTarget] = React.useState<{ datasource: GoviewDatasourceResp | null } | null>(null)
  const [deletingDatasource, setDeletingDatasource] = React.useState<GoviewDatasourceResp | null>(null)
  const [testingId, setTestingId] = React.useState<string | number | null>(null)
  const { hasPermission } = usePermission()
  const fullscreen = useFullscreenTransition()

  const canCreate = hasPermission(GOVIEW_PERMISSIONS.datasourceCreate)
  const canUpdate = hasPermission(GOVIEW_PERMISSIONS.datasourceEdit)
  const canTest = hasPermission(GOVIEW_PERMISSIONS.datasourceTest)
  const canDelete = hasPermission(GOVIEW_PERMISSIONS.datasourceDelete)

  const handleTest = React.useCallback(async (datasource: GoviewDatasourceResp) => {
    setTestingId(datasource.id)

    try {
      await runGoviewTestConnection(toTestReqFromRow(datasource), {
        onSuccess: () => toast.add({ title: `「${datasource.name}」连接成功`, type: 'success' }),
        onFailure: message => toast.add({ title: message, type: 'error' })
      })
    } finally {
      setTestingId(null)
    }
  }, [])

  const handleRowAction = React.useCallback(
    (action: DatasourceAction, datasource: GoviewDatasourceResp) => {
      if (action === 'edit') {
        setFormTarget({ datasource })
        return
      }

      if (action === 'test') {
        void handleTest(datasource)
        return
      }

      setDeletingDatasource(datasource)
    },
    [handleTest]
  )

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params: GoviewDatasourcePageQuery = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        keywords: keyword || undefined,
        dbType,
        status
      }
      return {
        queryKey: goviewKeys.datasourceList(params),
        queryFn: (signal: AbortSignal) => listGoviewDatasources(params, signal)
      }
    },
    [keyword, dbType, status]
  )

  const buildColumns = React.useCallback(
    (rowOffset: number) =>
      createDatasourceColumns({
        rowOffset,
        canUpdate,
        canTest,
        canDelete,
        testingId,
        onAction: handleRowAction
      }),
    [canUpdate, canTest, canDelete, testingId, handleRowAction]
  )

  const { query, table, resetPage, resetColumns } = useListTable<GoviewDatasourceResp, PageResp<GoviewDatasourceResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  const handleKeywordSearch = (next: string) => {
    setKeyword(next)
    resetPage()
  }

  const handleDbTypeChange = (value: string | null) => {
    setDbType(!value || value === 'all' ? undefined : (value as GoviewDbType))
    resetPage()
  }

  const handleStatusChange = (value: string | null) => {
    setStatus(!value || value === 'all' ? undefined : (Number(value) as GoviewStatus))
    resetPage()
  }

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-64"
        clearable
        placeholder="搜索数据源名称、编码"
        onSearch={handleKeywordSearch}
      />
      <FilterSelect
        label="库型"
        options={DB_TYPE_ITEMS}
        value={dbType ?? 'all'}
        onValueChange={handleDbTypeChange}
        className="w-full sm:w-36"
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
      columnLabels={DATASOURCE_COLUMN_LABELS}
      actions={
        canCreate ? (
          <Button className="w-full sm:w-auto" onClick={() => setFormTarget({ datasource: null })}>
            <Plus />
            新建数据源
          </Button>
        ) : null
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="数据源管理"
        description="维护大屏可引用的外部数据库连接"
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
            skeletonWidths={['mx-auto w-6', 'w-32', 'w-24', 'w-20', 'w-56', 'mx-auto w-16', 'w-32']}
          />
        </TableFillArea>
      </ListPageCard>

      <DatasourceFormDialog
        datasource={formTarget?.datasource ?? null}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
      />
      <DatasourceDeleteDialog
        datasource={deletingDatasource}
        open={deletingDatasource !== null}
        onClose={() => setDeletingDatasource(null)}
      />
    </>
  )
}
