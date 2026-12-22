import { createFileRoute } from '@tanstack/react-router'

import { EtlDatasourceList } from './-components/datasource-list'

/** 后端菜单 path `/etl/datasource`（数据源管理，component `etl/datasource/index`）。 */
export const Route = createFileRoute('/(main)/(app)/etl/datasource')({
  component: EtlDatasourceList
})
