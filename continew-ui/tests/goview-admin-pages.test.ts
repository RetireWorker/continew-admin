import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'

import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

import { GOVIEW_PERMISSIONS } from '@/lib/api/goview'
import { goviewKeys } from '@/lib/query-keys'
import { getRouter } from '@/router'
import { Route as DatasourcesRoute } from '@/routes/(main)/(app)/reports/datasources/route'
import { Route as DatasetsRoute } from '@/routes/(main)/(app)/reports/datasets/route'

const permissions = vi.hoisted(() => ({ current: [] as string[] }))

vi.mock('@/stores/auth/auth-provider', () => ({
  useAuthStore: (selector: (state: { permissions: string[] }) => unknown) =>
    selector({ permissions: permissions.current })
}))

function renderPage(Route: typeof DatasourcesRoute) {
  const client = new QueryClient()
  const Page = Route.options.component!
  return renderToStaticMarkup(createElement(QueryClientProvider, { client }, createElement(Page)))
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
  })

  it('keeps the option key outside the paged list entries', () => {
    // An options query must not collide with a paged entry, which a list reader would mis-shape.
    expect(goviewKeys.datasourceOptions()).not.toEqual(goviewKeys.datasourceList(undefined))
  })
})
