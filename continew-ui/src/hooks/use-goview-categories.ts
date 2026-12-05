import * as React from 'react'

import { useQuery } from '@tanstack/react-query'

import { listGoviewCategories, type GoviewCategoryBizType, type GoviewCategoryNode } from '@/lib/api/goview'
import { buildGoviewCategoryNameMap, categoryNameOf } from '@/lib/goview-category'
import { goviewKeys } from '@/lib/query-keys'

const EMPTY_CATEGORIES: GoviewCategoryNode[] = []
const EMPTY_NAMES = new Map<string, string>()

/**
 * 分类树查询。
 *
 * 列表页、树面板与表单共用同一个 query key，React Query 会去重；新增、修改、删除后只需
 * invalidate 该 key，树与所有引用分类名的列表列都会一起更新。
 */
export function useGoviewCategories(bizType: GoviewCategoryBizType) {
  const query = useQuery({
    queryKey: goviewKeys.categoryTree(bizType),
    queryFn: ({ signal }) => listGoviewCategories(bizType, signal),
    staleTime: 30_000
  })

  const categories = query.data ?? EMPTY_CATEGORIES
  const names = React.useMemo(
    () => (categories.length > 0 ? buildGoviewCategoryNameMap(categories) : EMPTY_NAMES),
    [categories]
  )

  const categoryName = React.useCallback(
    (categoryId: string | null | undefined) => categoryNameOf(categoryId, names),
    [names]
  )

  return {
    query,
    categories,
    categoryName
  }
}
