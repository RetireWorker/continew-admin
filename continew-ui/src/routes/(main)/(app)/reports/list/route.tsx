import { createFileRoute } from '@tanstack/react-router'

import { ReportList } from '../-components/report-list'

/** Menu path `/reports/list`; the component field plays no part in resolution. */
export const Route = createFileRoute('/(main)/(app)/reports/list')({
  component: ReportList
})
