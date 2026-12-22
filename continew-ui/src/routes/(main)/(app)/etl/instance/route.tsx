import { createFileRoute } from '@tanstack/react-router'

import { EtlInstanceList } from './-components/instance-list'

/** 后端菜单 path `/etl/instance`（任务实例监控）。 */
export const Route = createFileRoute('/(main)/(app)/etl/instance')({
  component: EtlInstanceList
})
