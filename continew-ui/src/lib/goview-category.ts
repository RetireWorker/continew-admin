import { FolderTree, Inbox, LayoutGrid } from 'lucide-react'

import type { TreeNodeData } from '@/components/ui/tree'
import type { GoviewCategoryBizType, GoviewCategoryNode } from '@/lib/api/goview'

/** 树中固定入口：全部（不传 categoryId）。 */
export const GOVIEW_CATEGORY_ALL_KEY = 'all'

/** 固定入口：未分类（后端约定 categoryId=0）。 */
export const GOVIEW_CATEGORY_UNCATEGORIZED_KEY = '0'

/** 构建分类树所需的最小行；既接受扁平列表，也接受后端已组装好的树。 */
export interface GoviewCategoryRow {
  id: string
  bizType: GoviewCategoryBizType
  parentId?: string | null
  name: string
  sort: number
}

/**
 * 同级排序：`sort` 升序，相同 `sort` 按 id 升序。
 *
 * id 可能是超过 `Number.MAX_SAFE_INTEGER` 的雪花 ID，比较时不能用 `Number`；全部为数字时
 * 用 BigInt 比较，其余情况退回字符串比较。
 */
function compareCategoryIds(left: string, right: string) {
  if (/^\d+$/.test(left) && /^\d+$/.test(right)) {
    const leftValue = BigInt(left)
    const rightValue = BigInt(right)
    return leftValue < rightValue ? -1 : leftValue > rightValue ? 1 : 0
  }

  return left < right ? -1 : left > right ? 1 : 0
}

function sortCategoryNodes(nodes: GoviewCategoryNode[]) {
  nodes.sort((left, right) => left.sort - right.sort || compareCategoryIds(left.id, right.id))

  for (const node of nodes) {
    sortCategoryNodes(node.children)
  }
}

function parentIdOf(row: GoviewCategoryRow) {
  return row.parentId === null || row.parentId === undefined || row.parentId === '' ? '0' : String(row.parentId)
}

/** 把扁平分类行组装成树；父节点不存在时按根节点处理，避免整条分支丢失。 */
export function buildGoviewCategoryTree(rows: readonly GoviewCategoryRow[]): GoviewCategoryNode[] {
  const nodes = new Map<string, GoviewCategoryNode>()

  for (const row of rows) {
    const id = String(row.id)
    nodes.set(id, {
      id,
      bizType: row.bizType,
      parentId: parentIdOf(row),
      name: row.name,
      sort: row.sort,
      children: []
    })
  }

  const roots: GoviewCategoryNode[] = []

  for (const node of nodes.values()) {
    if (node.parentId === '0' || node.parentId === node.id) {
      roots.push(node)
      continue
    }

    const parent = nodes.get(node.parentId)
    if (parent) {
      parent.children.push(node)
    } else {
      roots.push(node)
    }
  }

  sortCategoryNodes(roots)
  return roots
}

/** 深度优先展开分类树；重复 id（异常响应）只保留第一次出现。 */
export function flattenGoviewCategoryTree(nodes: readonly GoviewCategoryNode[]): GoviewCategoryNode[] {
  const result: GoviewCategoryNode[] = []
  const seen = new Set<string>()

  function visit(list: readonly GoviewCategoryNode[]) {
    for (const node of list) {
      if (seen.has(node.id)) {
        continue
      }

      seen.add(node.id)
      result.push(node)
      visit(node.children)
    }
  }

  visit(nodes)
  return result
}

/** 后端树 → 规范化树，供所有页面共享同一套排序与字符串 ID。 */
export function normalizeGoviewCategoryTree(nodes: readonly GoviewCategoryNode[]): GoviewCategoryNode[] {
  return buildGoviewCategoryTree(flattenGoviewCategoryTree(nodes))
}

/** 分类 id → 名称，用于列表列展示与表单回显。 */
export function buildGoviewCategoryNameMap(categories: readonly GoviewCategoryNode[]) {
  const names = new Map<string, string>()

  for (const node of flattenGoviewCategoryTree(categories)) {
    names.set(node.id, node.name)
  }

  return names
}

/**
 * 左树选择 → 列表查询参数。
 *
 * `all` 表示不过滤（返回 undefined）；`0` 表示未分类；其余原样返回字符串，绝不转数字。
 */
export function categoryIdForSelection(selection: string | null | undefined): string | undefined {
  if (!selection || selection === GOVIEW_CATEGORY_ALL_KEY) {
    return undefined
  }

  return selection
}

/** 列表行的分类展示：`null`/`0` 都表示未分类，已删除的引用回退为 ID。 */
export function categoryNameOf(categoryId: string | null | undefined, names: ReadonlyMap<string, string>) {
  if (!categoryId || categoryId === GOVIEW_CATEGORY_UNCATEGORIZED_KEY) {
    return '未分类'
  }

  return names.get(categoryId) ?? `分类 #${categoryId}`
}

/** 分类维护树的节点：子分类可挂操作，固定入口不带 data。 */
export function toGoviewCategoryFilterTreeData(
  categories: readonly GoviewCategoryNode[]
): TreeNodeData<GoviewCategoryNode>[] {
  return [
    {
      id: GOVIEW_CATEGORY_ALL_KEY,
      label: '全部',
      icon: LayoutGrid
    },
    {
      id: GOVIEW_CATEGORY_UNCATEGORIZED_KEY,
      label: '未分类',
      icon: Inbox
    },
    ...toGoviewCategoryPickerData(categories)
  ]
}

/** 分类选择器节点；`disabledIds` 用于移动时屏蔽自身与子孙。 */
export function toGoviewCategoryPickerData(
  categories: readonly GoviewCategoryNode[],
  disabledIds?: ReadonlySet<string>
): TreeNodeData<GoviewCategoryNode>[] {
  return categories.map(node => {
    const id = String(node.id)

    return {
      id,
      parentId: node.parentId === '0' ? null : node.parentId,
      label: node.name,
      icon: FolderTree,
      disabled: disabledIds?.has(id) || undefined,
      data: node,
      children: node.children.length > 0 ? toGoviewCategoryPickerData(node.children, disabledIds) : undefined
    }
  })
}
