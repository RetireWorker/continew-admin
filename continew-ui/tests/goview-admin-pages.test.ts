import { createElement, type ComponentType } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'

import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

import { GOVIEW_PERMISSIONS, type GoviewCategoryBizType, type GoviewCategoryNode } from '@/lib/api/goview'
import { goviewKeys } from '@/lib/query-keys'
import { getRouter } from '@/router'
import { GoviewCategoryTreePanel } from '@/routes/(main)/(app)/reports/-components/goview-category-tree-panel'
import { toGoviewProjectCreateReq } from '@/routes/(main)/(app)/reports/-components/report-create-dialog'
import { Route as DatasourcesRoute } from '@/routes/(main)/(app)/reports/datasources/route'
import { Route as DatasetsRoute } from '@/routes/(main)/(app)/reports/datasets/route'
import { Route as ReportsRoute } from '@/routes/(main)/(app)/reports/list/route'

const permissions = vi.hoisted(() => ({ current: [] as string[] }))

vi.mock('@/stores/auth/auth-provider', () => ({
  useAuthStore: (selector: (state: { permissions: string[] }) => unknown) =>
    selector({ permissions: permissions.current })
}))

interface RenderSeed {
  readonly bizType: GoviewCategoryBizType
  readonly categories: GoviewCategoryNode[]
}

function renderPage(Route: { readonly options: { readonly component?: ComponentType } }, seed?: RenderSeed) {
  const client = new QueryClient()

  if (seed) {
    client.setQueryData(goviewKeys.categoryTree(seed.bizType), seed.categories)
  }

  const Page = Route.options.component!
  return renderToStaticMarkup(createElement(QueryClientProvider, { client }, createElement(Page)))
}

const salesCategory: GoviewCategoryNode = {
  id: '1849000000000000001',
  bizType: 'report',
  parentId: '0',
  name: '销售分析',
  sort: 0,
  children: []
}

describe('report admin pages', () => {
  /**
   * The menu rows the backend inserts (ids 9040 / 9050) resolve by `path`, so a route that exists only
   * under another URL would render the 404 screen while the menu still looks correct.
   */
  it('resolves the menu paths of plan §7.1 to the new pages', () => {
    const router = getRouter()

    expect(router.routesByPath['/reports/datasources']?.options.component).toBe(DatasourcesRoute.options.component)
    expect(router.routesByPath['/reports/datasets']?.options.component).toBe(DatasetsRoute.options.component)
    expect(router.routesByPath['/reports/list']?.options.component).toBe(ReportsRoute.options.component)
  })

  it('renders the datasource page and hides the create button without the create permission', () => {
    permissions.current = [GOVIEW_PERMISSIONS.datasourceList]
    const markup = renderPage(DatasourcesRoute)

    expect(markup).toContain('数据源管理')
    expect(markup).toContain('维护大屏可引用的外部数据库连接')
    expect(markup).not.toContain('新建数据源')
  })

  it('offers the create action once the permission is granted', () => {
    permissions.current = [GOVIEW_PERMISSIONS.datasourceCreate]
    expect(renderPage(DatasourcesRoute)).toContain('新建数据源')
  })

  it('renders the dataset page and hides the create button without the create permission', () => {
    permissions.current = [GOVIEW_PERMISSIONS.datasetList]
    const markup = renderPage(DatasetsRoute)

    expect(markup).toContain('数据集管理')
    expect(markup).not.toContain('新建数据集')
  })

  it('offers the dataset create action to a dataset editor', () => {
    permissions.current = [GOVIEW_PERMISSIONS.datasetCreate]
    expect(renderPage(DatasetsRoute)).toContain('新建数据集')
  })

  it('renders the category tree but hides category maintenance without its permissions', () => {
    permissions.current = [GOVIEW_PERMISSIONS.list]
    const markup = renderPage(ReportsRoute, {
      bizType: 'report',
      categories: [salesCategory]
    })

    expect(markup).toContain('销售分析')
    expect(markup).toContain('全部')
    expect(markup).not.toContain('未分类')
    expect(markup).not.toContain('新建分类')
    expect(markup).not.toContain('分类操作')
  })

  it('hides the report create entry without the create permission', () => {
    permissions.current = [GOVIEW_PERMISSIONS.list]

    expect(renderPage(ReportsRoute)).not.toContain('新建报表')
  })

  it('offers the report create entry once the create permission is granted', () => {
    permissions.current = [GOVIEW_PERMISSIONS.list, GOVIEW_PERMISSIONS.create]

    expect(renderPage(ReportsRoute)).toContain('新建报表')
  })

  it('renders a residual 0 selection without an 未分类 node', () => {
    permissions.current = [GOVIEW_PERMISSIONS.list]
    const markup = renderToStaticMarkup(
      createElement(
        QueryClientProvider,
        { client: new QueryClient() },
        createElement(GoviewCategoryTreePanel, {
          bizType: 'report',
          categories: [salesCategory],
          isPending: false,
          isError: false,
          selectedKey: '0',
          onSelect: () => {},
          onRetry: () => {}
        })
      )
    )

    expect(markup).toContain('全部')
    expect(markup).toContain('销售分析')
    expect(markup).not.toContain('未分类')
  })

  it('shows category create and node actions only to the matching permission', () => {
    permissions.current = [GOVIEW_PERMISSIONS.list, GOVIEW_PERMISSIONS.categoryCreate]
    expect(renderPage(ReportsRoute)).toContain('新建分类')

    permissions.current = [
      GOVIEW_PERMISSIONS.list,
      GOVIEW_PERMISSIONS.categoryUpdate,
      GOVIEW_PERMISSIONS.categoryDelete
    ]
    const markup = renderPage(ReportsRoute, {
      bizType: 'report',
      categories: [salesCategory]
    })

    expect(markup).not.toContain('新建分类')
    expect(markup).toContain('分类操作')
  })

  it('renders the dataset category tree from the dataset bizType', () => {
    permissions.current = [GOVIEW_PERMISSIONS.datasetList]
    const markup = renderPage(DatasetsRoute, {
      bizType: 'dataset',
      categories: [{ ...salesCategory, bizType: 'dataset' }]
    })

    expect(markup).toContain('销售分析')
    expect(markup).toContain('全部')
    expect(markup).not.toContain('未分类')
    expect(markup).not.toContain('新建分类')
  })
})

describe('report create request', () => {
  it('trims the name and writes an empty category as 0', () => {
    expect(toGoviewProjectCreateReq({ projectName: ' 销售大屏 ', categoryId: '' })).toEqual({
      projectName: '销售大屏',
      categoryId: '0'
    })
  })

  it('keeps a selected category id as a string', () => {
    expect(toGoviewProjectCreateReq({ projectName: '销售大屏', categoryId: '1849000000000000001' })).toEqual({
      projectName: '销售大屏',
      categoryId: '1849000000000000001'
    })
  })
})

describe('query keys', () => {
  it('keeps the datasource and dataset trees under the report prefix so one invalidation clears both', () => {
    expect(goviewKeys.datasourceList({ page: 1, size: 10 })).toEqual([
      'report',
      'goview',
      'datasource',
      'list',
      { page: 1, size: 10 }
    ])
    expect(goviewKeys.datasetLists()).toEqual(['report', 'goview', 'dataset', 'list'])
    expect(goviewKeys.datasourceOptions()).toEqual(['report', 'goview', 'datasource', 'options'])
    expect(goviewKeys.categoryTree('report')).toEqual(['report', 'goview', 'category', 'tree', 'report'])
  })

  it('keeps the option key outside the paged list entries', () => {
    // An options query must not collide with a paged entry, which a list reader would mis-shape.
    expect(goviewKeys.datasourceOptions()).not.toEqual(goviewKeys.datasourceList(undefined))
  })
})
