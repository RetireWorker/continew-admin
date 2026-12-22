import { prettyJsonText } from './sql'

export interface InstanceMetricItem {
  key: string
  label: string
  value: string | number
}

/** 关键指标字段 → 中文名；未命中时展示原始键名。 */
export const INSTANCE_METRIC_LABELS: Readonly<Record<string, string>> = {
  SourceReceivedCount: '源读取记录数',
  SinkWriteCount: '目标写入记录数',
  SinkWriteSuccessCount: '目标写入成功数',
  SinkWriteFailedCount: '目标写入失败数',
  TotalReadCount: '总读取数',
  TotalWriteCount: '总写入数',
  TotalErrorCount: '总错误数',
  Duration: '耗时(ms)'
}

/**
 * 解析实例指标。已知键按固定顺序展示；一个都没命中时退回全部字段，
 * 让未知引擎版本也能看到数据。
 */
export function parseInstanceMetrics(metricsJson?: string | null): InstanceMetricItem[] {
  if (!metricsJson) return []

  let parsed: unknown
  try {
    parsed = JSON.parse(metricsJson)
  } catch {
    return []
  }

  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return []
  const record = parsed as Record<string, unknown>

  const known = Object.entries(INSTANCE_METRIC_LABELS).flatMap<InstanceMetricItem>(([key, label]) => {
    const value = record[key]
    if (value === null || value === undefined) return []
    return [{ key, label, value: typeof value === 'object' ? JSON.stringify(value) : (value as string | number) }]
  })

  if (known.length > 0) return known

  return Object.entries(record).flatMap<InstanceMetricItem>(([key, value]) => {
    if (value === null || value === undefined) return []
    return [{ key, label: key, value: typeof value === 'object' ? JSON.stringify(value) : String(value) }]
  })
}

export function formatMetricsJson(metricsJson?: string | null): string {
  return prettyJsonText(metricsJson)
}
