import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { type ColumnDef, useTable } from '@tanstack/react-table'
import { Blocks, RotateCcw } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { FilterSelect } from '@/components/filter-select'
import { ListPageCard } from '@/components/list-page-card'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusBadge } from '@/components/status-cell'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { TextCell } from '@/components/text-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { usePermission } from '@/hooks/use-permission'
import {
  ETL_PERMISSIONS,
  etlKeys,
  listEtlConnectors,
  refreshAllEtlConnectorCache,
  refreshEtlConnectorCache,
  type EtlConnectorInfoResp
} from '@/lib/api/etl'
import { dataTableFeatures, type DataTableFeatures } from '@/lib/data-table-features'

import { ConnectorRulesDrawer } from './connector-rules-drawer'

const PLUGIN_TYPE_ITEMS = [
  { value: 'all', label: '全部类型' },
  { value: 'source', label: '源连接器（source）' },
  { value: 'sink', label: '目标连接器（sink）' },
  { value: 'transform', label: '转换器（transform）' }
]

const PLUGIN_TYPE_LABELS: Record<string, string> = {
  source: '源连接器',
  sink: '目标连接器',
  transform: '转换器'
}

const PLUGIN_TYPE_TONE: Record<string, 'info' | 'primary' | 'caution'> = {
  source: 'info',
  sink: 'primary',
  transform: 'caution'
}

const COLUMN_LABELS: Record<string, string> = {
  pluginType: '类型',
  ruleCount: '参数数量',
  versionTag: '版本标识',
  cached: '缓存状态',
  expireTime: '缓存过期时间'
}

type ConnectorRow = EtlConnectorInfoResp & { key: string }

const EMPTY_ROWS: ConnectorRow[] = []

/** 连接器规则（菜单 `/etl/connector`）：查看引擎连接器的可选参数规则并管理规则缓存。 */
export function EtlConnectorList() {
  const [pluginType, setPluginType] = React.useState<string | undefined>(undefined)
  const [pluginName, setPluginName] = React.useState('')
  const [ruleTarget, setRuleTarget] = React.useState<{ pluginType: string; pluginName: string } | null>(null)
  const [refreshingKey, setRefreshingKey] = React.useState<string | null>(null)
  const { hasPermission } = usePermission()
  const queryClient = useQueryClient()
  const fullscreen = useFullscreenTransition()

  const canList = hasPermission(ETL_PERMISSIONS.connectorList)

  const connectors = useQuery({
    queryKey: etlKeys.connectorList(),
    queryFn: () => listEtlConnectors()
  })

  const rows = React.useMemo<ConnectorRow[]>(() => {
    const name = pluginName.trim().toLowerCase()
    return (connectors.data ?? [])
      .map(item => ({ ...item, key: `${item.pluginType}-${item.pluginName}` }))
      .filter(item => {
        if (pluginType && item.pluginType !== pluginType) return false
        if (name && !item.pluginName.toLowerCase().includes(name)) return false
        return true
      })
  }, [connectors.data, pluginName, pluginType])

  const refreshOne = useMutation({
    mutationFn: (row: ConnectorRow) => refreshEtlConnectorCache(row.pluginType, row.pluginName),
    onMutate: row => setRefreshingKey(row.key),
    onSuccess: (_data, row) => {
      toast.add({ title: `连接器 [${row.pluginName}] 规则缓存已刷新`, type: 'success' })
      void queryClient.invalidateQueries({ queryKey: etlKeys.connectorList() })
    },
    onSettled: () => setRefreshingKey(null)
  })

  const refreshAll = useMutation({
    mutationFn: () => refreshAllEtlConnectorCache(),
    onSuccess: count => {
      toast.add({ title: `已刷新 ${count} 个连接器的规则缓存`, type: 'success' })
      void queryClient.invalidateQueries({ queryKey: etlKeys.connectorList() })
    }
  })

  const columns = React.useMemo<ColumnDef<DataTableFeatures, ConnectorRow>[]>(
    () => [
      {
        accessorKey: 'pluginName',
        header: '连接器名称',
        cell: ({ row }) => <TextCell value={row.original.pluginName} className="font-mono text-xs" />
      },
      {
        id: 'pluginType',
        header: () => <div className="text-center">类型</div>,
        cell: ({ row }) => (
          <div className="flex justify-center">
            <StatusBadge
              tone={PLUGIN_TYPE_TONE[row.original.pluginType] ?? 'neutral'}
              label={PLUGIN_TYPE_LABELS[row.original.pluginType] ?? row.original.pluginType}
            />
          </div>
        )
      },
      {
        id: 'ruleCount',
        header: () => (
          <div className="text-center" title="未缓存时无法统计参数数量，可点击「查看规则」触发加载">
            参数数量
          </div>
        ),
        cell: ({ row }) => (
          <div className="text-center tabular-nums">
            {row.original.ruleCount === null || row.original.ruleCount === undefined ? '-' : row.original.ruleCount}
          </div>
        )
      },
      {
        id: 'versionTag',
        header: '版本标识',
        cell: ({ row }) => <TextCell value={row.original.versionTag} className="font-mono text-xs" />
      },
      {
        id: 'cached',
        header: () => <div className="text-center">缓存状态</div>,
        cell: ({ row }) => {
          const record = row.original
          const tone = record.cached ? 'success' : record.expireTime ? 'warning' : 'neutral'
          const label = record.cached ? '已缓存' : record.expireTime ? '已过期' : '未缓存'
          return (
            <div className="flex justify-center">
              <StatusBadge tone={tone} label={label} />
            </div>
          )
        }
      },
      {
        id: 'expireTime',
        header: '缓存过期时间',
        cell: ({ row }) => <TextCell value={row.original.expireTime} />
      },
      {
        id: 'actions',
        header: () => <div className="text-center">操作</div>,
        enableHiding: false,
        cell: ({ row }) => (
          <div className="flex items-center justify-center">
            <RowActionsMenu>
              <DropdownMenuItem
                onClick={() =>
                  setRuleTarget({ pluginType: row.original.pluginType, pluginName: row.original.pluginName })
                }
              >
                <Blocks />
                查看规则
              </DropdownMenuItem>
              <DropdownMenuItem
                disabled={refreshingKey === row.original.key}
                onClick={() => refreshOne.mutate(row.original)}
              >
                <RotateCcw />
                刷新缓存
              </DropdownMenuItem>
            </RowActionsMenu>
          </div>
        )
      }
    ],
    [refreshOne, refreshingKey]
  )

  const table = useTable({
    features: dataTableFeatures,
    data: rows.length > 0 ? rows : EMPTY_ROWS,
    columns,
    enableColumnPinning: false,
    getRowId: row => row.key
  })

  const reset = () => {
    setPluginType(undefined)
    setPluginName('')
  }

  const filters = (
    <>
      <FilterSelect
        label="类型"
        options={PLUGIN_TYPE_ITEMS}
        value={pluginType ?? 'all'}
        onValueChange={value => setPluginType(!value || value === 'all' ? undefined : value)}
        className="w-full sm:w-44"
      />
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-56"
        clearable
        placeholder="连接器名称，如 Jdbc"
        onSearch={value => setPluginName(value)}
      />
      <Button variant="outline" size="sm" className="gap-1" onClick={reset}>
        <RotateCcw />
        重置
      </Button>
    </>
  )

  const actions = (
    <TableToolbar
      table={table}
      className="w-full xl:w-auto xl:justify-end"
      isRefreshing={connectors.isFetching && !connectors.isPending}
      isFullscreen={fullscreen.isFullscreen}
      onRefresh={() => void connectors.refetch()}
      onToggleFullscreen={fullscreen.toggleFullscreen}
      onResetColumns={() => table.resetColumnVisibility()}
      columnLabels={COLUMN_LABELS}
      actions={
        canList ? (
          <Button
            className="w-full gap-1 sm:w-auto"
            disabled={refreshAll.isPending}
            title="逐个回源引擎重新拉取全部连接器规则，引擎不可达时较慢"
            onClick={() => refreshAll.mutate()}
          >
            {refreshAll.isPending ? <Spinner /> : <RotateCcw />}
            刷新全部缓存
          </Button>
        ) : null
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="连接器规则"
        description="展示 SeaTunnel 引擎可用的源/目标/转换连接器及其参数规则，并管理规则缓存"
        filters={filters}
        actions={actions}
        fullscreen={fullscreen}
      >
        <DataTable
          table={table}
          isLoading={connectors.isPending}
          isError={connectors.isError}
          isShowingPreviousRows={false}
          onRetry={() => void connectors.refetch()}
          fillHeight
          showPagination={false}
          emptyTitle="暂无连接器"
          skeletonWidths={['w-28', 'mx-auto w-20', 'mx-auto w-12', 'w-24', 'mx-auto w-20', 'w-32', 'mx-auto w-16']}
        />
      </ListPageCard>

      <ConnectorRulesDrawer target={ruleTarget} open={ruleTarget !== null} onClose={() => setRuleTarget(null)} />
    </>
  )
}
