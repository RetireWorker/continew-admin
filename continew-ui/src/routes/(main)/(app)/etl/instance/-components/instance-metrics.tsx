import { formatMetricsJson, parseInstanceMetrics } from '@/lib/etl/metrics'

interface InstanceMetricsProps {
  readonly metricsJson?: string
}

/** 实例指标面板：解析已知指标键为卡片，并展示原始指标 JSON。 */
export function InstanceMetrics({ metricsJson }: InstanceMetricsProps) {
  const metrics = parseInstanceMetrics(metricsJson)
  const rawJson = formatMetricsJson(metricsJson)

  if (metrics.length === 0 && !rawJson) {
    return <p className="py-3 text-center text-sm text-muted-foreground">暂无指标数据</p>
  }

  return (
    <div className="space-y-3">
      {metrics.length > 0 ? (
        <div className="grid grid-cols-2 gap-3 rounded-md bg-muted/40 p-3 sm:grid-cols-3">
          {metrics.map(item => (
            <div key={item.key} className="flex flex-col gap-0.5">
              <span className="text-xs text-muted-foreground">{item.label}</span>
              <span className="text-lg font-semibold tabular-nums">{item.value}</span>
            </div>
          ))}
        </div>
      ) : (
        <p className="py-2 text-center text-sm text-muted-foreground">暂无指标数据</p>
      )}
      {rawJson ? (
        <pre className="max-h-60 overflow-auto rounded-md bg-muted/50 p-3 font-mono text-xs break-all whitespace-pre-wrap">
          {rawJson}
        </pre>
      ) : null}
    </div>
  )
}
