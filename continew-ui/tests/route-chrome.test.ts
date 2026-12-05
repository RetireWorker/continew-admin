import { describe, expect, it } from 'vitest'

import {
  hasBareChrome,
  hasCurrentRouteChrome,
  hasDarkTheme,
  hasImmersiveChrome,
  normalizePathname
} from '@/layouts/route-chrome'
import { isDarkRoutePath } from '@/lib/preferences/route-theme'
import { Route as DesignRoute } from '@/routes/(main)/(app)/reports/design/route'
import { Route as ViewRoute } from '@/routes/(main)/(app)/reports/view/route'

describe('route shell metadata', () => {
  it('marks the report preview as bare and the designer as dark plus immersive', () => {
    expect(ViewRoute.options.staticData).toEqual({ chrome: 'bare' })
    expect(DesignRoute.options.staticData).toEqual({ theme: 'dark', immersive: true })
  })

  it('recognises a bare route anywhere in the match tree', () => {
    expect(hasBareChrome([{}, { staticData: { chrome: 'bare' } }])).toBe(true)
    expect(hasBareChrome([{}, { staticData: undefined }, { staticData: { chrome: 'panel' } }])).toBe(false)
  })

  it('recognises the designer dark and immersive declarations', () => {
    expect(hasDarkTheme([{}, { staticData: { theme: 'dark' } }])).toBe(true)
    expect(hasDarkTheme([{}, { staticData: { theme: 'light' } }])).toBe(false)
    expect(hasImmersiveChrome([{}, { staticData: { immersive: true } }])).toBe(true)
    expect(hasImmersiveChrome([{}, { staticData: { immersive: false } }])).toBe(false)
  })

  it('matches the presented route when either pathname has a trailing slash', () => {
    const designer = [{ pathname: '/reports/design/', staticData: DesignRoute.options.staticData }]

    expect(normalizePathname('/reports/design/')).toBe('/reports/design')
    expect(normalizePathname('/reports/design///')).toBe('/reports/design')
    expect(normalizePathname('/')).toBe('/')
    expect(hasCurrentRouteChrome(designer, '/reports/design', hasDarkTheme)).toBe(true)
    expect(hasCurrentRouteChrome(designer, '/reports/design/', hasImmersiveChrome)).toBe(true)
    expect(hasCurrentRouteChrome(designer, '/reports/list', hasDarkTheme)).toBe(false)
    expect(hasCurrentRouteChrome(designer, '/reports/list', hasDarkTheme, true)).toBe(true)
    expect(isDarkRoutePath('/reports/design/')).toBe(true)
    expect(isDarkRoutePath('/reports/design')).toBe(true)
    expect(isDarkRoutePath('/reports/list/')).toBe(false)
  })
})
