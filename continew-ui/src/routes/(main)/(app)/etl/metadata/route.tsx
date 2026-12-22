import { createFileRoute } from '@tanstack/react-router'

import { MetadataBrowser } from './-components/metadata-browser'

/** 后端菜单 path `/etl/metadata`（元数据浏览，含 SQL 查询页签）。 */
export const Route = createFileRoute('/(main)/(app)/etl/metadata')({
  component: MetadataBrowser
})
