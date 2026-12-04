import { createFileRoute } from '@tanstack/react-router'

import { DatasourceList } from '../-components/datasource-list'

/** Menu path `/reports/datasources` (id 9040, component `reports/datasources/index`). */
export const Route = createFileRoute('/(main)/(app)/reports/datasources')({
  component: DatasourceList
})
