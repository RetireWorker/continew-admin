import { describe, expect, it } from 'vitest'

import {
  extractGoviewSqlPlaceholders,
  parseGoviewDatasetParams,
  serializeGoviewDatasetParams,
  type GoviewDatasourceResp
} from '@/lib/api/goview'
import { toTestReqFromRow } from '@/routes/(main)/(app)/reports/-components/datasource-list'
import { diffSqlAndParams, validateRows } from '@/routes/(main)/(app)/reports/-components/dataset-form-drawer'
import {
  formatPreviewCell,
  missingPreviewParams,
  toPreviewParamValue
} from '@/routes/(main)/(app)/reports/-components/dataset-preview-panel'
import { validateJdbcUrl } from '@/routes/(main)/(app)/reports/-components/datasource-form-dialog'

describe('params_json round trip', () => {
  it('reads the plan wire shape', () => {
    const json = '[{"name":"year","type":"NUMBER","required":true,"default":"2026"}]'
    expect(parseGoviewDatasetParams(json)).toEqual([{ name: 'year', type: 'NUMBER', required: true, default: '2026' }])
  })

  it('drops unusable entries instead of breaking the list', () => {
    expect(parseGoviewDatasetParams(null)).toEqual([])
    expect(parseGoviewDatasetParams('')).toEqual([])
    expect(parseGoviewDatasetParams('not json')).toEqual([])
    expect(parseGoviewDatasetParams('{"name":"year"}')).toEqual([])
    expect(parseGoviewDatasetParams('[1,null,{},{"name":""},{"name":"ok"}]')).toEqual([
      { name: 'ok', type: 'STRING', required: false, default: null }
    ])
  })

  it('coerces an unknown type to STRING so the editor cannot emit a bogus value', () => {
    expect(parseGoviewDatasetParams('[{"name":"a","type":"BLOB"}]')).toEqual([
      { name: 'a', type: 'STRING', required: false, default: null }
    ])
  })

  it('stores null for an empty table and trims when writing back', () => {
    expect(serializeGoviewDatasetParams([])).toBeNull()
    expect(serializeGoviewDatasetParams([{ name: '  ', type: 'STRING', required: true }])).toBeNull()
    expect(
      serializeGoviewDatasetParams([
        { name: ' year ', type: 'NUMBER', required: true, default: '  ' },
        { name: 'flag', type: 'BOOLEAN', required: false, default: 'true' }
      ])
    ).toEqual(
      JSON.stringify([
        { name: 'year', type: 'NUMBER', required: true, default: null },
        { name: 'flag', type: 'BOOLEAN', required: false, default: 'true' }
      ])
    )
  })
})

describe('SQL placeholder extraction', () => {
  it('finds each name once, in order', () => {
    expect(extractGoviewSqlPlaceholders('select * from t where a = :year and b = :region or c = :year')).toEqual([
      'year',
      'region'
    ])
  })

  it('ignores a colon that is not an identifier', () => {
    expect(extractGoviewSqlPlaceholders("select 'a:b' as x, 12:00 as y")).toEqual(['b'])
    expect(extractGoviewSqlPlaceholders('select 1')).toEqual([])
  })
})

describe('dataset parameter table validation', () => {
  const row = (name: string, extra = {}) => ({
    id: name,
    name,
    type: 'STRING' as const,
    required: false,
    default: '',
    ...extra
  })

  it('reports undeclared and unused names in both directions', () => {
    const sql = 'select * from t where year = :year'
    expect(diffSqlAndParams(sql, [row('region')])).toEqual({
      undeclared: ['year'],
      unused: ['region'],
      duplicated: []
    })
    expect(diffSqlAndParams(sql, [row('year')]).undeclared).toEqual([])
  })

  it('accepts a matching table and a blank in-progress row', () => {
    const sql = 'select * from t where year = :year'
    expect(validateRows(sql, [row('year'), row('')])).toBeNull()
  })

  it('rejects names that are not identifiers, duplicates and interpolation', () => {
    expect(validateRows('select :year from t', [row('1year')])).toMatch(/不合法/)
    expect(validateRows('select :year, :year from t', [row('year'), row('year')])).toMatch(/重复/)
    expect(validateRows('select * from t where a = ${x}', [row('year')])).toMatch(/\$\{\}/)
  })

  it('names the missing declarations so the fix is obvious', () => {
    expect(validateRows('select * from t where a = :year and b = :region', [])).toMatch(/未声明的参数：year、region/)
    expect(validateRows('select 1', [row('year')])).toMatch(/未使用/)
  })
})

describe('preview parameter handling', () => {
  it('sends null for a blank value and casts by declared type', () => {
    expect(toPreviewParamValue('  ', 'STRING')).toBeNull()
    expect(toPreviewParamValue('2026', 'NUMBER')).toBe(2026)
    expect(toPreviewParamValue('abc', 'NUMBER')).toBe('abc')
    expect(toPreviewParamValue('true', 'BOOLEAN')).toBe(true)
    expect(toPreviewParamValue('0', 'BOOLEAN')).toBe(false)
    expect(toPreviewParamValue('2026-01-02', 'DATE')).toBe('2026-01-02')
  })

  it('blocks the run when a required parameter has neither value nor default', () => {
    const params = [
      { name: 'year', type: 'NUMBER' as const, required: true, default: null },
      { name: 'region', type: 'STRING' as const, required: true, default: '华东' },
      { name: 'note', type: 'STRING' as const, required: false, default: null }
    ]

    expect(missingPreviewParams(params, {})).toEqual(['year'])
    expect(missingPreviewParams(params, { year: '2026' })).toEqual([])
    expect(missingPreviewParams(params, { year: '  ' })).toEqual(['year'])
  })

  it('renders every JSON value as readable text', () => {
    expect(formatPreviewCell(null)).toBe('—')
    expect(formatPreviewCell('')).toBe('—')
    expect(formatPreviewCell(0)).toBe('0')
    expect(formatPreviewCell(false)).toBe('false')
    expect(formatPreviewCell({ a: 1 })).toBe('{"a":1}')
  })
})

describe('datasource form guards', () => {
  const row: GoviewDatasourceResp = {
    id: 7,
    name: '业务库',
    code: 'biz',
    dbType: 'MYSQL',
    jdbcUrl: 'jdbc:mysql://10.0.0.12:3306/biz',
    username: 'reader',
    poolSize: 5,
    queryTimeout: 30,
    status: 1,
    remarks: null,
    createTime: null,
    updateTime: null
  }

  it('requires the selected db_type prefix', () => {
    expect(validateJdbcUrl('', 'MYSQL')).toBe('请输入 JDBC 地址')
    expect(validateJdbcUrl('jdbc:postgresql://10.0.0.1:5432/biz', 'MYSQL')).toMatch(/jdbc:mysql:\/\//)
    expect(validateJdbcUrl('jdbc:oracle:thin:@//10.0.0.1:1521/ORCL', 'ORACLE')).toBeNull()
    expect(validateJdbcUrl('JDBC:DM://10.0.0.1:5236', 'DM')).toBeNull()
  })

  it('rejects the JDBC parameters that enable deserialization or local reads', () => {
    expect(validateJdbcUrl('jdbc:mysql://h/db?autoDeserialize=true', 'MYSQL')).toMatch(/危险/)
    expect(validateJdbcUrl('jdbc:mysql://h/db?allowLoadLocalInfile=true', 'MYSQL')).toMatch(/危险/)
    expect(validateJdbcUrl('jdbc:mysql://h/db?useSSL=false', 'MYSQL')).toBeNull()
  })

  it('omits the password from the row-built test body so the stored one is reused', () => {
    const body = toTestReqFromRow(row)

    expect(body).not.toHaveProperty('password')
    expect(body.datasourceId).toBe(7)
    expect(body.jdbcUrl).toBe(row.jdbcUrl)
    expect(body.status).toBe(1)
  })
})
