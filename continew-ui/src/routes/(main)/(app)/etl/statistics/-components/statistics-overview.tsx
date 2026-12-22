import type { ReactNode } from 'react'

import { useQuery } from '@tanstack/react-query'
import { Activity, RefreshCw } from 'lucide-react'

import { QueryState } from '@/components/query-state'
import { StatusBadge } from '@/components/status-cell'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { usePermission } from '@/hooks/use-permission'
import { ETL_PERMISSIONS, etlKeys, getEngineOverview, getStatisticsOverview, getStatisticsTrend } from '@/lib/api/etl'

import { StatusPieChart, TrendBarChart } from './statistics-charts'

interface StatCard {
  readonly label: string
  readonly value: string | number
  readonly className?: string
}

/** ETL 统计（菜单 `/etl/statistics`）：引擎监控、实例总览、状态分布、7 天趋势。 */
export function EtlStatisticsOverview() {
  const { hasPermission } = usePermission()
  const canRefreshEngine = hasPermission(ETL_PERMISSIONS.instanceList)

  const overview = useQuery({
    queryKey: etlKeys.statisticsOverview(),
    queryFn: ({ signal }) => getStatisticsOverview(signal)
  })
  const trend = useQuery({
    queryKey: etlKeys.statisticsTrend(),
    queryFn: ({ signal }) => getStatisticsTrend(signal)
  })
  const engine = useQuery({
    queryKey: etlKeys.engineOverview(),
    queryFn: ({ signal }) => getEngineOverview(signal)
  })

  const data = overview.data
  const statCards: StatCard[] = [
    { label: '总实例', value: data?.total ?? 0 },
    { label: '今日执行', value: data?.todayCount ?? 0 },
    { label: '成功', value: data?.successCount ?? 0, className: 'text-status-success-foreground' },
    { label: '失败', value: data?.failedCount ?? 0, className: 'text-destructive' },
    { label: '运行中', value: data?.runningCount ?? 0, className: 'text-status-info-foreground' },
    { label: '成功率', value: `${data?.successRate ?? 0}%` }
  ]

  const trendRows = [...(trend.data ?? [])].sort((a, b) => String(b.date).localeCompare(String(a.date)))

  return (
    <div className="flex flex-1 flex-col gap-4 overflow-y-auto p-4 md:p-6">
      <Card>
        <CardHeader className="flex-row items-center justify-between gap-2">
          <div className="flex flex-col gap-1">
            <CardTitle>
              <h2 className="flex items-center gap-2 text-base font-medium">
                <Activity className="size-4" />
                SeaTunnel 引擎监控
              </h2>
            </CardTitle>
            <CardDescription>实时查看引擎连通性与作业计数</CardDescription>
          </div>
          {canRefreshEngine ? (
            <Button
              variant="outline"
              size="sm"
              className="gap-1"
              disabled={engine.isFetching}
              onClick={() => void engine.refetch()}
            >
              <RefreshCw className={engine.isFetching ? 'animate-spin' : undefined} />
              刷新
            </Button>
          ) : null}
        </CardHeader>
        <CardContent>
          {engine.isPending ? (
            <Skeleton className="h-24 w-full" />
          ) : engine.isError ? (
            <QueryState state="error" className="h-24" onRetry={() => void engine.refetch()} />
          ) : (
            <dl className="grid grid-cols-1 gap-x-6 gap-y-4 text-sm sm:grid-cols-2 md:grid-cols-3">
              <EngineItem label="连通性">
                <StatusBadge
                  tone={engine.data?.reachable ? 'success' : 'danger'}
                  label={engine.data?.reachable ? '正常' : '异常'}
                />
              </EngineItem>
              <EngineItem label="引擎地址">{engine.data?.engineUrl || '-'}</EngineItem>
              <EngineItem label="检测消息">{engine.data?.message || '-'}</EngineItem>
              <EngineItem label="运行中作业">
                <span className="font-semibold text-status-info-foreground">{engine.data?.runningCount ?? 0}</span>
              </EngineItem>
              <EngineItem label="已完成作业">
                <span className="font-semibold text-status-success-foreground">{engine.data?.finishedCount ?? 0}</span>
              </EngineItem>
              <EngineItem label="失败作业">
                <span className="font-semibold text-destructive">{engine.data?.failedCount ?? 0}</span>
              </EngineItem>
            </dl>
          )}
        </CardContent>
      </Card>

      <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 md:grid-cols-6">
        {statCards.map(card => (
          <Card key={card.label} className="gap-1 py-4">
            <CardContent className="px-4">
              <p className="text-xs text-muted-foreground">{card.label}</p>
              {overview.isPending ? (
                <Skeleton className="mt-1 h-8 w-16" />
              ) : (
                <p className={`mt-1 text-2xl font-semibold tabular-nums ${card.className ?? ''}`}>{card.value}</p>
              )}
            </CardContent>
          </Card>
        ))}
      </div>

      <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>
              <h3 className="text-sm font-medium">实例状态分布</h3>
            </CardTitle>
          </CardHeader>
          <CardContent>
            {overview.isPending ? (
              <Skeleton className="h-60 w-full" />
            ) : overview.isError ? (
              <QueryState state="error" className="h-60" onRetry={() => void overview.refetch()} />
            ) : data && data.total > 0 ? (
              <StatusPieChart overview={data} />
            ) : (
              <QueryState state="empty" className="h-60" title="暂无实例数据" />
            )}
          </CardContent>
        </Card>
        <Card>
          <CardHeader>
            <CardTitle>
              <h3 className="text-sm font-medium">7 天执行趋势</h3>
            </CardTitle>
          </CardHeader>
          <CardContent>
            {trend.isPending ? (
              <Skeleton className="h-60 w-full" />
            ) : trend.isError ? (
              <QueryState state="error" className="h-60" onRetry={() => void trend.refetch()} />
            ) : (trend.data ?? []).length > 0 ? (
              <TrendBarChart data={trend.data ?? []} />
            ) : (
              <QueryState state="empty" className="h-60" title="暂无趋势数据" />
            )}
          </CardContent>
        </Card>
      </div>

      <Card>
        <CardHeader>
          <CardTitle>
            <h3 className="text-sm font-medium">最近 7 天同步趋势</h3>
          </CardTitle>
        </CardHeader>
        <CardContent>
          <div className="overflow-auto rounded-md border">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>日期</TableHead>
                  <TableHead className="text-right">总执行</TableHead>
                  <TableHead className="text-right">成功</TableHead>
                  <TableHead className="text-right">失败</TableHead>
                  <TableHead className="text-right">源读取</TableHead>
                  <TableHead className="text-right">目标写入</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {trendRows.length > 0 ? (
                  trendRows.map(row => (
                    <TableRow key={row.date}>
                      <TableCell>{row.date}</TableCell>
                      <TableCell className="text-right tabular-nums">{row.total ?? 0}</TableCell>
                      <TableCell className="text-right text-status-success-foreground tabular-nums">
                        {row.success ?? 0}
                      </TableCell>
                      <TableCell className="text-right text-destructive tabular-nums">{row.failed ?? 0}</TableCell>
                      <TableCell className="text-right tabular-nums">{row.sourceCount ?? 0}</TableCell>
                      <TableCell className="text-right tabular-nums">{row.sinkCount ?? 0}</TableCell>
                    </TableRow>
                  ))
                ) : (
                  <TableRow>
                    <TableCell colSpan={6} className="py-8 text-center text-sm text-muted-foreground">
                      暂无趋势数据
                    </TableCell>
                  </TableRow>
                )}
              </TableBody>
            </Table>
          </div>
        </CardContent>
      </Card>
    </div>
  )
}

function EngineItem({ label, children }: { readonly label: string; readonly children: ReactNode }) {
  return (
    <div className="flex flex-col gap-1">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="wrap-break-word">{children}</dd>
    </div>
  )
}
