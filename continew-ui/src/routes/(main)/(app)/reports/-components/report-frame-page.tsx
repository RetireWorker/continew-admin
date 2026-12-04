import { ArrowLeft } from 'lucide-react'
import { useNavigate } from '@tanstack/react-router'

import { GoviewFrame } from '@/components/goview-frame'
import { QueryState } from '@/components/query-state'
import { Button } from '@/components/ui/button'
import { usePermission } from '@/hooks/use-permission'
import { GOVIEW_PERMISSIONS } from '@/lib/api/goview'
import type { GoviewMode } from '@/lib/goview-bridge'

interface ReportFramePageProps {
  readonly mode: GoviewMode
  /** From `?reportId=`; absent when the user opens the URL by hand. */
  readonly reportId?: string
}

const PAGE_COPY: Record<GoviewMode, { title: string; permission: string; missing: string }> = {
  design: {
    title: '报表设计',
    permission: GOVIEW_PERMISSIONS.design,
    missing: '未指定报表，请从报表列表进入设计器。'
  },
  view: {
    title: '报表预览',
    permission: GOVIEW_PERMISSIONS.view,
    missing: '未指定报表，请从报表列表打开预览。'
  }
}

/**
 * Screen shell for one embedded GoView surface.
 *
 * The frame is keyed on the report id by `GoviewFrame` itself, so changing `?reportId=` remounts the
 * iframe and re-launches with a fresh token instead of reusing the previous report's document.
 */
export function ReportFramePage({ mode, reportId }: ReportFramePageProps) {
  const copy = PAGE_COPY[mode]
  const { hasPermission } = usePermission()
  const navigate = useNavigate()

  const canOpen = hasPermission(copy.permission)

  const handleBack = () => {
    void navigate({ to: '/reports/list' })
  }

  return (
    // The shell supplies the page padding; this column only has to claim the remaining height so the
    // iframe gets a real box instead of a zero-height flex item.
    <div className="flex min-h-0 flex-1 flex-col gap-3">
      <header className="flex flex-wrap items-center gap-2">
        <Button variant="outline" size="sm" onClick={handleBack}>
          <ArrowLeft />
          返回列表
        </Button>
        <h1 className="text-base font-semibold tracking-tight">{copy.title}</h1>
        {reportId ? <span className="text-xs text-muted-foreground tabular-nums">报表 ID：{reportId}</span> : null}
      </header>

      {!canOpen ? (
        <QueryState state="error" title={`没有 ${copy.permission} 权限`} className="flex-1" />
      ) : !reportId ? (
        <QueryState state="empty" title={copy.missing} onRetry={handleBack} className="flex-1" />
      ) : (
        <GoviewFrame mode={mode} projectId={reportId} className="rounded-xl border" />
      )}
    </div>
  )
}
