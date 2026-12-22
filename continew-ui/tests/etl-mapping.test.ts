import { describe, expect, it } from 'vitest'

import type { FieldMappingItem, TableColumn } from '@/lib/api/etl'
import {
  buildAutoMapping,
  buildMultiTableMappings,
  compactMappings,
  detectPrimaryKeys,
  parseMappingJson,
  resetMappingByType,
  resolveMultiTableCache
} from '@/lib/etl/mapping'

function column(columnName: string): TableColumn {
  return { columnName, dataType: 12, typeName: 'VARCHAR', columnSize: 64, nullable: true }
}

describe('自动映射', () => {
  it('同名忽略大小写匹配，未匹配的目标字段以 DEFAULT 列出', () => {
    const rows = buildAutoMapping([column('ID'), column('NAME')], [column('id'), column('created_at')])

    expect(rows).toHaveLength(2)
    expect(rows[0]).toMatchObject({ sourceField: 'ID', targetField: 'id', type: 'AUTO' })
    expect(rows[1]).toMatchObject({ sourceField: null, targetField: 'created_at', type: 'DEFAULT' })
  })
})

describe('映射类型切换', () => {
  const base: FieldMappingItem = {
    sourceField: 'name',
    targetField: 'name',
    type: 'AUTO',
    defaultValue: 'x',
    expression: 'UPPER(name)',
    replaceRule: { a: 'b' }
  }

  it('切到 DEFAULT 清空源字段与表达式/替换规则，保留默认值', () => {
    expect(resetMappingByType(base, 'DEFAULT')).toMatchObject({
      type: 'DEFAULT',
      sourceField: null,
      expression: null,
      replaceRule: null,
      defaultValue: 'x'
    })
  })

  it('切到 REPLACE 清空默认值并初始化空规则对象', () => {
    expect(resetMappingByType(base, 'REPLACE')).toMatchObject({
      type: 'REPLACE',
      defaultValue: null,
      expression: null,
      replaceRule: {}
    })
  })
})

describe('主键与压缩', () => {
  it('只收集勾选为主键且有目标字段的行', () => {
    expect(
      detectPrimaryKeys([
        { targetField: 'id', type: 'AUTO', primaryKey: true },
        { targetField: 'code', type: 'AUTO', primaryKey: true },
        { targetField: 'name', type: 'AUTO', primaryKey: false }
      ])
    ).toBe('id,code')
  })

  it('丢弃完全空白的映射行，但保留仅剩主键标记的行', () => {
    const rows: FieldMappingItem[] = [
      { sourceField: null, targetField: '', type: 'MANUAL' },
      { sourceField: null, targetField: '', type: 'MANUAL', primaryKey: true }
    ]
    expect(compactMappings(rows)).toHaveLength(1)
  })
})

describe('多表映射', () => {
  const rows = [{ sourceTable: 'a' }, { sourceTable: 'b' }, { sourceTable: 'c' }]

  it('只输出仍有映射行的表', () => {
    expect(buildMultiTableMappings(rows, { a: [{ targetField: 'x', type: 'MANUAL' }] })).toEqual({
      a: [{ targetField: 'x', type: 'MANUAL' }]
    })
  })

  it('扁平数组作为所有表的初始映射，各组互不共享引用', () => {
    const parsed = parseMappingJson(JSON.stringify([{ targetField: 'id', type: 'AUTO' }]))
    const cache = resolveMultiTableCache(parsed, ['a', 'b'])

    expect(cache.a).toEqual([{ targetField: 'id', type: 'AUTO', primaryKey: false }])
    expect(cache.b).toEqual(cache.a)
    expect(cache.a).not.toBe(cache.b)
  })

  it('对象格式只载入当前存在的表', () => {
    const parsed = parseMappingJson(JSON.stringify({ a: [{ targetField: 'id', type: 'AUTO' }], gone: [] }))
    expect(Object.keys(resolveMultiTableCache(parsed, ['a', 'b']))).toEqual(['a'])
  })
})
