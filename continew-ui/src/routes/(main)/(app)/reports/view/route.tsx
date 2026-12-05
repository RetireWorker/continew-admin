import { createFileRoute } from '@tanstack/react-router'
import { z } from 'zod'

import type { AppRouteStaticData } from '@/layouts/route-chrome'

import { ReportFramePage } from '../-components/report-frame-page'

const searchSchema = z.object({
  reportId: z.string().optional()
})

/** Menu path `/reports/view`, opened by the list page's 预览 action (published snapshot only). */
export const Route = createFileRoute('/(main)/(app)/reports/view')({
  validateSearch: searchSchema,
  // The preview owns the viewport; the admin frame would only shrink the report.
  staticData: { chrome: 'bare' } satisfies AppRouteStaticData,
  component: ReportViewPage
})

function ReportViewPage() {
  const { reportId } = Route.useSearch()

  return <ReportFramePage mode="view" reportId={reportId} />
}
