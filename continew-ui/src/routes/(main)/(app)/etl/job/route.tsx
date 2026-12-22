import { createFileRoute } from '@tanstack/react-router'

import { EtlJobList } from './-components/job-list'

/** 后端菜单 path `/etl/job`（任务管理，component `etl/job/index`）。 */
export const Route = createFileRoute('/(main)/(app)/etl/job')({
  component: EtlJobList
})
