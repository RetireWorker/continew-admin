import { createFileRoute } from '@tanstack/react-router'

import { EtlConnectorList } from './-components/connector-list'

/** 后端菜单 path `/etl/connector`（连接器规则，component `etl/connector/index`）。 */
export const Route = createFileRoute('/(main)/(app)/etl/connector')({
  component: EtlConnectorList
})
