import { createFileRoute } from '@tanstack/react-router'
import { z } from 'zod'

import type { AppRouteStaticData } from '@/layouts/route-chrome'

import { ReportFramePage } from '../-components/report-frame-page'

/**
 * `?reportId=` is optional so a hand-opened URL shows "no report selected" instead of failing
 * validation; a real entry always comes from the list page.
 */
const searchSchema = z.object({
  reportId: z.string().optional()
})

/** Menu path `/reports/design`, opened by the list page's 设计 action. */
export const Route = createFileRoute('/(main)/(app)/reports/design')({
  validateSearch: searchSchema,
  // The designer can expand over the admin frame without remounting its iframe.
  staticData: { immersive: true } satisfies AppRouteStaticData,
  component: ReportDesignPage
})

function ReportDesignPage() {
  const { reportId } = Route.useSearch()

  return <ReportFramePage mode="design" reportId={reportId} />
}
