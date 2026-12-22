import { createFileRoute } from '@tanstack/react-router'

import { EtlStatisticsOverview } from './-components/statistics-overview'

/** 后端菜单 path `/etl/statistics`（任务统计，component `etl/statistics/index`）。 */
export const Route = createFileRoute('/(main)/(app)/etl/statistics')({
  component: EtlStatisticsOverview
})
