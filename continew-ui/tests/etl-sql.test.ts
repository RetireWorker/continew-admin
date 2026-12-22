import { describe, expect, it } from 'vitest'

import { buildPreviewSql, isDdlStatement, prettyJsonText, quoteIdentifier, summarizeSql } from '@/lib/etl/sql'

describe('SQL 方言', () => {
  it('按库型引用标识符', () => {
    expect(quoteIdentifier('T_USER', 'oracle')).toBe('"T_USER"')
    expect(quoteIdentifier('a"b', 'dameng')).toBe('"a""b"')
    expect(quoteIdentifier('t_user', 'mysql')).toBe('`t_user`')
    expect(quoteIdentifier('t_user', 'sqlserver')).toBe('[t_user]')
    expect(quoteIdentifier('t_user', 'postgresql')).toBe('t_user')
    expect(quoteIdentifier('', 'mysql')).toBe('')
  })

  it('按库型生成限行预览语句', () => {
    expect(buildPreviewSql('t_user', 'oracle', 100)).toBe('SELECT * FROM t_user WHERE ROWNUM <= 100;')
    expect(buildPreviewSql('t_user', 'dameng', 100)).toBe('SELECT * FROM t_user WHERE ROWNUM <= 100;')
    expect(buildPreviewSql('t_user', 'sqlserver', 100)).toBe('SELECT TOP 100 * FROM t_user;')
    expect(buildPreviewSql('t_user', 'mysql', 100)).toBe('SELECT * FROM t_user LIMIT 100;')
    expect(buildPreviewSql('t_user', undefined, 50)).toBe('SELECT * FROM t_user LIMIT 50;')
  })

  it('只把 CREATE/ALTER/DROP 判为 DDL', () => {
    expect(isDdlStatement(' alter table t add c int ')).toBe(true)
    expect(isDdlStatement('drop table t')).toBe(true)
    expect(isDdlStatement('select * from t where created = 1')).toBe(false)
    expect(isDdlStatement('update t set a = 1')).toBe(false)
  })
})

describe('JSON 与摘要', () => {
  it('美化 JSON，非法输入原样返回', () => {
    expect(prettyJsonText('{"a":1}')).toBe('{\n  "a": 1\n}')
    expect(prettyJsonText('oops')).toBe('oops')
    expect(prettyJsonText('')).toBe('')
  })

  it('摘要压缩空白并截断', () => {
    expect(summarizeSql('select  a,\n b from t')).toBe('select a, b from t')
    expect(summarizeSql('x'.repeat(12), 10)).toBe(`${'x'.repeat(10)}...`)
  })
})
