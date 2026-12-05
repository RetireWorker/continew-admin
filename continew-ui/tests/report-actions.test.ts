import { describe, expect, it } from 'vitest'

import { GOVIEW_PERMISSIONS, goviewLaunchPermission } from '@/lib/api/goview'
import { getPublishActions } from '@/routes/(main)/(app)/reports/-components/report-columns'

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
