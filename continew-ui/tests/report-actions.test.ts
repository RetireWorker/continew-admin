import { afterEach, describe, expect, it, vi } from 'vitest'

import { GOVIEW_PERMISSIONS, goviewLaunchPermission } from '@/lib/api/goview'
import { openReportPreview } from '@/routes/(main)/(app)/reports/-components/report-list'
import { getPublishActions } from '@/routes/(main)/(app)/reports/-components/report-columns'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

describe('report launch scope', () => {
  it('requires the designer permission for a draft preview token', () => {
    expect(goviewLaunchPermission('view', 'draft')).toBe(GOVIEW_PERMISSIONS.design)
  })

  it('keeps the published snapshot on the view permission', () => {
    expect(goviewLaunchPermission('view')).toBe(GOVIEW_PERMISSIONS.view)
    expect(goviewLaunchPermission('design')).toBe(GOVIEW_PERMISSIONS.design)
  })
})

describe('report publish actions', () => {
  it('offers only publish before the first release', () => {
    expect(getPublishActions(false)).toEqual([{ action: 'publish', label: '发布' }])
  })

  it('offers republish and unpublish after release', () => {
    expect(getPublishActions(true)).toEqual([
      { action: 'republish', label: '发布更新' },
      { action: 'unpublish', label: '取消发布' }
    ])
  })
})

describe('report list preview', () => {
  const previewOpen = () => {
    const open = vi.fn()
    vi.stubGlobal('window', { open })
    return open
  }

  it('opens the published snapshot in a new tab instead of routing the list away', () => {
    const open = previewOpen()
    openReportPreview('42')

    expect(open).toHaveBeenCalledOnce()
    expect(open).toHaveBeenCalledWith('/reports/view?reportId=42', '_blank', 'noopener,noreferrer')
  })

  it('keeps the deployment sub-path in the new tab address', () => {
    vi.stubEnv('BASE_URL', '/admin/')
    const open = previewOpen()

    openReportPreview(42)

    expect(open).toHaveBeenCalledWith('/admin/reports/view?reportId=42', '_blank', 'noopener,noreferrer')
  })
})
