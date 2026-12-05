import { useTable } from '@tanstack/react-table'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'

import type { GoviewDatasetResp } from '@/lib/api/goview'
import { dataTableFeatures } from '@/lib/data-table-features'
import { createDatasetColumns } from '@/routes/(main)/(app)/reports/-components/dataset-columns'

const dataset: GoviewDatasetResp = {
  id: 11,
  categoryId: '1849000000000000001',
  datasourceId: 7,
  code: 'sales_by_region',
  name: '区域销售额',
  sqlText: 'select region, sum(amount) as amount from sales where year = :year group by region',
  params: [{ name: 'year', type: 'NUMBER', required: true, defaultValue: '2026' }],
  maxRows: 2000,
  cacheSeconds: 30,
  status: 1,
  remarks: null,
  createTime: '2026-12-04 10:00:00',
  updateTime: '2026-12-04 11:00:00'
}

function renderRow(
  overrides: Partial<GoviewDatasetResp> = {},
  permissions: { canUpdate?: boolean; canDelete?: boolean } = {},
  datasourceName: (id: string | number) => string | null = () => null
) {
  function DatasetRow() {
    const table = useTable({
      features: dataTableFeatures,
      data: [{ ...dataset, ...overrides }],
      columns: createDatasetColumns({
        rowOffset: 0,
        datasourceName,
        categoryName: () => '销售分析',
        canUpdate: permissions.canUpdate ?? true,
        canDelete: permissions.canDelete ?? true,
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
  return renderToStaticMarkup(createElement(DatasetRow))
}

describe('dataset columns', () => {
  it('renders the agreed columns in order', () => {
    const ids = [...renderRow().matchAll(/data-column="([^"]+)"/g)].map(([, id]) => id)

    expect(ids).toEqual([
      'index',
      'name',
      'code',
      'datasourceId',
      'categoryId',
      'params',
      'maxRows',
      'status',
      'updateTime',
      'actions'
    ])
  })

  it('prefers the joined datasource name, then the option lookup, then the raw id', () => {
    expect(renderRow({ datasourceName: '业务库' }, {}, () => '列表名')).toContain('业务库')
    expect(renderRow({ datasourceName: null }, {}, () => '列表名')).toContain('列表名')
    expect(renderRow({ datasourceName: null }, {}, () => null)).toContain('#7')
  })

  it('renders the category name resolved from the shared category tree', () => {
    expect(renderRow()).toContain('销售分析')
  })

  it('summarizes declared parameters and flags the required ones', () => {
    const markup = renderRow()

    expect(markup).toContain('year*')
    expect(renderRow({ params: null })).toContain('—')
    expect(renderRow({ params: [{ name: '', type: 'STRING', required: false }] })).toContain('—')
  })

  it('never renders the SQL text into the list row', () => {
    expect(renderRow()).not.toContain('sum(amount)')
  })

  it('keeps delete available without edit permission and drops the column with neither', () => {
    expect(renderRow({}, { canUpdate: false })).toContain('data-column="actions"')
    expect(renderRow({}, { canUpdate: false, canDelete: false })).not.toContain('data-column="actions"')
  })
})
