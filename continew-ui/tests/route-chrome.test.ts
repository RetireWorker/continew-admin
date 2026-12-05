import { describe, expect, it } from 'vitest'

import { hasBareChrome } from '@/layouts/route-chrome'
import { Route as DesignRoute } from '@/routes/(main)/(app)/reports/design/route'
import { Route as ViewRoute } from '@/routes/(main)/(app)/reports/view/route'

describe('route shell metadata', () => {
  it('marks the report preview as bare and leaves the designer in the admin frame', () => {
    expect(ViewRoute.options.staticData).toEqual({ chrome: 'bare' })
    expect(DesignRoute.options.staticData).toBeUndefined()
  })

  it('recognises a bare route anywhere in the match tree', () => {
    expect(hasBareChrome([{}, { staticData: { chrome: 'bare' } }])).toBe(true)
    expect(hasBareChrome([{}, { staticData: undefined }, { staticData: { chrome: 'panel' } }])).toBe(false)
  })
})
