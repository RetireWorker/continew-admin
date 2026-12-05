import { createFileRoute } from '@tanstack/react-router'
import { z } from 'zod'

import type { AppRouteStaticData } from '@/layouts/route-chrome'

import { ReportFramePage } from '../-components/report-frame-page'

const searchSchema = z.object({
  reportId: z.string().optional(),
  /** Only the designer's preview message sets this; a bare URL keeps reading the published snapshot. */
  scope: z.literal('draft').optional()
})

/** Menu path `/reports/view`, opened by the list page's 预览 action or the designer's 预览 action. */
export const Route = createFileRoute('/(main)/(app)/reports/view')({
  validateSearch: searchSchema,
  // The preview owns the viewport; the admin frame would only shrink the report.
  staticData: { chrome: 'bare' } satisfies AppRouteStaticData,
  component: ReportViewPage
})

function ReportViewPage() {
  const { reportId, scope } = Route.useSearch()

  return <ReportFramePage mode="view" reportId={reportId} scope={scope} />
}
