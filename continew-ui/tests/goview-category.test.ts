import { describe, expect, it } from 'vitest'

import type { GoviewCategoryNode } from '@/lib/api/goview'
import {
  buildGoviewCategoryNameMap,
  buildGoviewCategoryTree,
  categoryIdForSelection,
  categoryNameOf,
  flattenGoviewCategoryTree,
  GOVIEW_CATEGORY_ALL_KEY,
  GOVIEW_CATEGORY_UNCATEGORIZED_KEY,
  normalizeGoviewCategoryTree,
  toGoviewCategoryFilterTreeData
} from '@/lib/goview-category'

const BIG_PARENT = '1849000000000000002'
const BIG_ROOT = '1849000000000000001'
const BIG_CHILD_A = '1849000000000000003'
const BIG_CHILD_B = '1849000000000000004'

const rows = [
  { id: BIG_CHILD_B, bizType: 'report' as const, parentId: BIG_PARENT, name: '华东', sort: 2 },
  { id: BIG_PARENT, bizType: 'report' as const, parentId: '0', name: '销售分析', sort: 0 },
  { id: BIG_ROOT, bizType: 'report' as const, parentId: '0', name: '经营分析', sort: 0 },
  { id: BIG_CHILD_A, bizType: 'report' as const, parentId: BIG_PARENT, name: '华南', sort: 1 }
]

function idsOf(nodes: readonly GoviewCategoryNode[]): string[] {
  return nodes.map(node => node.id)
}

describe('goview category tree', () => {
  it('builds the hierarchy from flat rows, sorting siblings by sort and then id', () => {
    const tree = buildGoviewCategoryTree(rows)

    expect(idsOf(tree)).toEqual([BIG_ROOT, BIG_PARENT])
    expect(idsOf(tree[1].children)).toEqual([BIG_CHILD_A, BIG_CHILD_B])
    expect(tree[1].children[1].parentId).toBe(BIG_PARENT)
  })

  it('keeps snowflake ids exact strings instead of rounding them through Number', () => {
    const tree = buildGoviewCategoryTree(rows)

    expect(tree[1].id).toBe(BIG_PARENT)
    expect(typeof tree[1].id).toBe('string')
    expect(tree[1].id).not.toBe(String(Number(BIG_PARENT)))
  })

  it('flattens depth-first and normalizes a tree delivered by the backend', () => {
    const backendTree: GoviewCategoryNode[] = [
      {
        id: BIG_PARENT,
        bizType: 'report',
        parentId: '0',
        name: '销售分析',
        sort: 0,
        children: [
          {
            id: BIG_CHILD_B,
            bizType: 'report',
            parentId: BIG_PARENT,
            name: '华东',
            sort: 2,
            children: []
          },
          {
            id: BIG_CHILD_A,
            bizType: 'report',
            parentId: BIG_PARENT,
            name: '华南',
            sort: 1,
            children: []
          }
        ]
      }
    ]

    expect(idsOf(flattenGoviewCategoryTree(backendTree))).toEqual([BIG_PARENT, BIG_CHILD_B, BIG_CHILD_A])
    expect(idsOf(normalizeGoviewCategoryTree(backendTree)[0].children)).toEqual([BIG_CHILD_A, BIG_CHILD_B])
  })

  it('gives 全部 and category ids the agreed semantics without an 未分类 entry', () => {
    expect(categoryIdForSelection(GOVIEW_CATEGORY_ALL_KEY)).toBeUndefined()
    expect(categoryIdForSelection(GOVIEW_CATEGORY_UNCATEGORIZED_KEY)).toBe('0')
    expect(categoryIdForSelection(BIG_PARENT)).toBe(BIG_PARENT)
    expect(categoryIdForSelection('')).toBeUndefined()

    const filterTree = toGoviewCategoryFilterTreeData(buildGoviewCategoryTree(rows))
    expect(filterTree.map(node => node.id)).toEqual([GOVIEW_CATEGORY_ALL_KEY, BIG_ROOT, BIG_PARENT])
    expect(filterTree.map(node => node.label)).not.toContain('未分类')
    expect(filterTree[0].label).toBe('全部')
  })

  it('maps category ids to names and falls back to 未分类 for null and 0', () => {
    const names = buildGoviewCategoryNameMap(buildGoviewCategoryTree(rows))

    expect(categoryNameOf(null, names)).toBe('未分类')
    expect(categoryNameOf(undefined, names)).toBe('未分类')
    expect(categoryNameOf('0', names)).toBe('未分类')
    expect(categoryNameOf(BIG_CHILD_A, names)).toBe('华南')
    expect(categoryNameOf('999', names)).toBe('分类 #999')
  })
})
