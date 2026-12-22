import { createFileRoute } from '@tanstack/react-router'

import { EtlSqlHistoryList } from './-components/sql-history-list'

/** 后端菜单 path `/etl/sql-history`（SQL 执行历史，component `etl/sql-history/index`）。 */
export const Route = createFileRoute('/(main)/(app)/etl/sql-history')({
  component: EtlSqlHistoryList
})
