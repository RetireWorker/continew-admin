import { createFileRoute } from '@tanstack/react-router'

import { EtlConfigTemplateList } from './-components/config-template-list'

/** 后端菜单 path `/etl/config-template`（配置模板，component `etl/config-template/index`）。 */
export const Route = createFileRoute('/(main)/(app)/etl/config-template')({
  component: EtlConfigTemplateList
})
