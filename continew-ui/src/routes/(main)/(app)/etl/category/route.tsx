import { createFileRoute } from '@tanstack/react-router'

import { EtlCategoryList } from './-components/category-list'

/** 后端菜单 path `/etl/category`（分类管理，component `etl/category/index`）。 */
export const Route = createFileRoute('/(main)/(app)/etl/category')({
  component: EtlCategoryList
})
