import { describe, expect, it } from 'vitest'

import { toIdValue } from '@/lib/etl/id'

/** CosID 雪花 ID：约 1.849×10¹⁸，远大于 Number.MAX_SAFE_INTEGER（2⁵³-1）。 */
const SNOWFLAKE_ID = '1849000000000000001'

describe('雪花 ID 选择值', () => {
  it('超出 2^53 的 ID 经过选择边界仍逐位保留', () => {
    expect(Number.MAX_SAFE_INTEGER).toBeLessThan(Number(SNOWFLAKE_ID))
    expect(toIdValue(SNOWFLAKE_ID)).toBe(SNOWFLAKE_ID)
  })

  it('对照：走 Number 会被四舍五入，证明旧实现确实改写 ID', () => {
    expect(String(Number(SNOWFLAKE_ID))).not.toBe(SNOWFLAKE_ID)
  })

  it('请求载荷 JSON 序列化不改写字符串 ID', () => {
    const payload = { datasourceId: SNOWFLAKE_ID, sql: 'select 1' }
    expect(JSON.parse(JSON.stringify(payload)).datasourceId).toBe(SNOWFLAKE_ID)
  })

  it('空选择归一为 undefined，并去除首尾空白', () => {
    expect(toIdValue('')).toBeUndefined()
    expect(toIdValue('   ')).toBeUndefined()
    expect(toIdValue(undefined)).toBeUndefined()
    expect(toIdValue(null)).toBeUndefined()
    expect(toIdValue('  4821 ')).toBe('4821')
  })
})
