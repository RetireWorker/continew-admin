import { createFileRoute } from '@tanstack/react-router'

import { DatasetList } from '../-components/dataset-list'

/** Menu path `/reports/datasets` (id 9050, component `reports/datasets/index`). */
export const Route = createFileRoute('/(main)/(app)/reports/datasets')({
  component: DatasetList
})
