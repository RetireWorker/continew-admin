import { beforeEach, describe, expect, it, vi } from 'vitest'

const httpMock = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  put: vi.fn(),
  del: vi.fn()
}))
vi.mock('@/lib/http', () => ({ http: httpMock }))

import {
  listGoviewCategories,
  listGoviewDatasets,
  listGoviewProjects,
  updateGoviewCategory,
  updateGoviewProject,
  type GoviewCategoryNode
} from '@/lib/api/goview'

const BIG_CATEGORY = '1849000000000000001'
const BIG_CHILD = '1849000000000000002'

describe('goview category API', () => {
  beforeEach(() => {
    httpMock.get.mockReset()
    httpMock.put.mockReset()
  })

  it('requests the tree by bizType and normalizes sibling order before caching it', async () => {
    httpMock.get.mockResolvedValue([
      {
        id: BIG_CHILD,
        bizType: 'report',
        parentId: BIG_CATEGORY,
        name: '华东',
        sort: 0,
        children: []
      },
      {
        id: BIG_CATEGORY,
        bizType: 'report',
        parentId: '0',
        name: '销售分析',
        sort: 0,
        children: []
      }
    ] satisfies GoviewCategoryNode[])

    const tree = await listGoviewCategories('report')

    expect(httpMock.get).toHaveBeenCalledWith('/goview/admin/categories', {
      query: { bizType: 'report' },
      signal: undefined
    })
    expect(tree).toHaveLength(1)
    expect(tree[0].id).toBe(BIG_CATEGORY)
    expect(tree[0].children[0].id).toBe(BIG_CHILD)
  })

  it('keeps path ids and body parentId as strings when moving a category', async () => {
    httpMock.put.mockResolvedValue(undefined)

    await updateGoviewCategory(BIG_CHILD, { name: '华东', parentId: BIG_CATEGORY })

    expect(httpMock.put).toHaveBeenCalledWith(`/goview/admin/categories/${BIG_CHILD}`, {
      name: '华东',
      parentId: BIG_CATEGORY
    })
    const [, body] = httpMock.put.mock.calls[0]
    expect(typeof (body as { parentId: string }).parentId).toBe('string')
  })

  it('keeps a large report categoryId as a string in the update body', async () => {
    httpMock.put.mockResolvedValue(undefined)

    await updateGoviewProject(BIG_CHILD, {
      projectName: '销售大屏',
      categoryId: BIG_CATEGORY
    })

    expect(httpMock.put).toHaveBeenCalledWith(`/goview/admin/projects/${BIG_CHILD}`, {
      projectName: '销售大屏',
      categoryId: BIG_CATEGORY
    })
  })

  it('sends the selected category as a string query parameter for both lists', async () => {
    httpMock.get.mockResolvedValue({ list: [], total: 0 })

    await listGoviewProjects({ page: 1, size: 10, categoryId: BIG_CATEGORY })
    await listGoviewDatasets({ page: 1, size: 10, categoryId: BIG_CATEGORY })

    expect(httpMock.get).toHaveBeenNthCalledWith(1, '/goview/admin/projects', {
      query: { page: 1, size: 10, categoryId: BIG_CATEGORY },
      signal: undefined
    })
    expect(httpMock.get).toHaveBeenNthCalledWith(2, '/goview/admin/datasets', {
      query: { page: 1, size: 10, categoryId: BIG_CATEGORY },
      signal: undefined
    })
  })
})
