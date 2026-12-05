import { describe, expect, it } from 'vitest'

import { hasBareChrome, hasCurrentRouteChrome, hasImmersiveChrome, normalizePathname } from '@/layouts/route-chrome'
import { Route as DesignRoute } from '@/routes/(main)/(app)/reports/design/route'
import { Route as ViewRoute } from '@/routes/(main)/(app)/reports/view/route'

describe('route shell metadata', () => {
  it('marks the report preview as bare and the designer as immersive', () => {
    expect(ViewRoute.options.staticData).toEqual({ chrome: 'bare' })
    expect(DesignRoute.options.staticData).toEqual({ immersive: true })
  })

  it('recognises a bare route anywhere in the match tree', () => {
    expect(hasBareChrome([{}, { staticData: { chrome: 'bare' } }])).toBe(true)
    expect(hasBareChrome([{}, { staticData: undefined }, { staticData: { chrome: 'panel' } }])).toBe(false)
  })

  it('recognises the designer immersive declaration', () => {
    expect(hasImmersiveChrome([{}, { staticData: { immersive: true } }])).toBe(true)
    expect(hasImmersiveChrome([{}, { staticData: { immersive: false } }])).toBe(false)
  })

  it('matches the presented route when either pathname has a trailing slash', () => {
    const designer = [{ pathname: '/reports/design/', staticData: DesignRoute.options.staticData }]

    expect(normalizePathname('/reports/design/')).toBe('/reports/design')
    expect(normalizePathname('/reports/design///')).toBe('/reports/design')
    expect(normalizePathname('/')).toBe('/')
    expect(hasCurrentRouteChrome(designer, '/reports/design/', hasImmersiveChrome)).toBe(true)
    expect(hasCurrentRouteChrome(designer, '/reports/list', hasImmersiveChrome)).toBe(false)
    expect(hasCurrentRouteChrome(designer, '/reports/list', hasImmersiveChrome, true)).toBe(true)

    const preview = [{ pathname: '/reports/view', staticData: ViewRoute.options.staticData }]
    expect(hasCurrentRouteChrome(preview, '/reports/view', hasBareChrome)).toBe(true)
  })
})
