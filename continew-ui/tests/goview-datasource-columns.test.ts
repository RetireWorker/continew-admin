import { useTable } from '@tanstack/react-table'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'

import type { GoviewDatasourceResp } from '@/lib/api/goview'
import { dataTableFeatures } from '@/lib/data-table-features'
import { createDatasourceColumns } from '@/routes/(main)/(app)/reports/-components/datasource-columns'

const datasource: GoviewDatasourceResp = {
  id: 7,
  name: '业务库',
  code: 'biz_mysql',
  dbType: 'MYSQL',
  jdbcUrl: 'jdbc:mysql://10.0.0.12:3306/biz?useUnicode=true',
  username: 'reader',
  hasPassword: true,
  poolSize: 5,
  queryTimeout: 30,
  status: 1,
  remarks: null,
  createTime: '2026-12-04 10:00:00',
  updateTime: null
}

function renderRow(
  overrides: Partial<GoviewDatasourceResp> = {},
  permissions: { canUpdate?: boolean; canTest?: boolean; canDelete?: boolean } = {},
  rowOffset = 0,
  testingId: string | number | null = null
) {
  function DatasourceRow() {
    const table = useTable({
      features: dataTableFeatures,
      data: [{ ...datasource, ...overrides }],
      columns: createDatasourceColumns({
        rowOffset,
        canUpdate: permissions.canUpdate ?? true,
        canTest: permissions.canTest ?? true,
        canDelete: permissions.canDelete ?? true,
        testingId,
        onAction: vi.fn()
      })
    })
    return table
      .getRowModel()
      .rows[0].getVisibleCells()
      .map(cell =>
        createElement('div', { key: cell.id, 'data-column': cell.column.id }, createElement(table.FlexRender, { cell }))
      )
  }
  return renderToStaticMarkup(createElement(DatasourceRow))
}

describe('datasource columns', () => {
  it('renders the agreed columns in order', () => {
    const markup = renderRow()
    const ids = [...markup.matchAll(/data-column="([^"]+)"/g)].map(([, id]) => id)

    expect(ids).toEqual(['index', 'name', 'code', 'dbType', 'jdbcUrl', 'status', 'createTime', 'actions'])
  })

  it('shows the serial number continuous across pages', () => {
    expect(renderRow({}, { canUpdate: false, canTest: false, canDelete: false }, 20)).toContain('>21<')
  })

  it('labels the db_type and never renders a password', () => {
    const markup = renderRow({ hasPassword: true })

    expect(markup).toContain('MySQL')
    // The row type has no password field at all; a stored secret must not leak through extras either.
    expect(markup).not.toMatch(/password/i)
    expect(markup).not.toContain(datasource.username)
  })

  it('marks a disabled row and the row whose test is running', () => {
    expect(renderRow({ status: 2 })).toContain('禁用')
    expect(renderRow({ status: 1 })).toContain('启用')

    // The row under test shows a spinner and is disabled; other rows stay clickable so one slow
    // connection cannot look like it froze the whole table.
    const running = renderRow({}, {}, 0, datasource.id)
    expect(running).toContain('title="测试中"')
    expect(running).toContain('data-slot="spinner"')
    expect(running).toMatch(/aria-label="测试连接"[^>]*disabled|disabled[^>]*aria-label="测试连接"/)

    const idle = renderRow({}, {}, 0, 'other-id')
    expect(idle).toContain('title="测试连接"')
    expect(idle).not.toContain('data-slot="spinner"')
  })

  it('hides the test button without the test permission and keeps the edit button otherwise', () => {
    const noTest = renderRow({}, { canTest: false })

    expect(noTest).not.toContain('测试连接')
    expect(noTest).toContain('aria-label="修改数据源"')
  })

  it('drops the action column without any action permission', () => {
    const markup = renderRow({}, { canUpdate: false, canTest: false, canDelete: false })

    expect(markup).not.toContain('data-column="actions"')
    expect(markup).not.toContain('测试连接')
  })
})
