import { describe, expect, it } from 'vitest'

import { parseInstanceMetrics } from '@/lib/etl/metrics'

describe('实例指标', () => {
  it('已知字段按固定顺序展示', () => {
    const items = parseInstanceMetrics(JSON.stringify({ Duration: 1200, SinkWriteCount: 9, SourceReceivedCount: 10 }))

    expect(items.map(item => item.label)).toEqual(['源读取记录数', '目标写入记录数', '耗时(ms)'])
    expect(items[2].value).toBe(1200)
  })

  it('一个已知字段都没有时退回全部字段', () => {
    const items = parseInstanceMetrics(JSON.stringify({ foo: 1, bar: { a: 2 } }))

    expect(items).toEqual([
      { key: 'foo', label: 'foo', value: '1' },
      { key: 'bar', label: 'bar', value: '{"a":2}' }
    ])
  })

  it('空值、非法 JSON、非对象都返回空列表', () => {
    expect(parseInstanceMetrics(undefined)).toEqual([])
    expect(parseInstanceMetrics('nope')).toEqual([])
    expect(parseInstanceMetrics('[1,2]')).toEqual([])
  })
})
