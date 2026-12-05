import { afterEach, beforeEach, describe, expect, it } from 'vitest'

import { applyRouteTheme, applyThemeMode, type ThemeTarget } from '@/lib/preferences/theme-utils'

function themeRoot() {
  const classes = new Set<string>()
  const attributes = new Map<string, string>()

  return {
    classList: {
      add: (...names: string[]) => names.forEach(name => classes.add(name)),
      remove: (...names: string[]) => names.forEach(name => classes.delete(name)),
      contains: (name: string) => classes.has(name),
      toggle: (name: string, force?: boolean) => {
        const enabled = force ?? !classes.has(name)
        if (enabled) classes.add(name)
        else classes.delete(name)
        return enabled
      }
    },
    style: { colorScheme: '' },
    getAttribute: (name: string) => attributes.get(name) ?? null,
    setAttribute: (name: string, value: string) => attributes.set(name, value)
  } as unknown as ThemeTarget
}

describe('route theme', () => {
  let root: ThemeTarget

  beforeEach(() => {
    root = themeRoot()
    Object.defineProperty(globalThis, 'document', {
      configurable: true,
      value: { documentElement: root }
    })
    applyRouteTheme(null)
    applyThemeMode('light')
  })

  afterEach(() => {
    Reflect.deleteProperty(globalThis, 'document')
  })

  it('forces dark on the document root and restores the user theme when the route ends', () => {
    expect(root.classList.contains('dark')).toBe(false)

    applyRouteTheme('dark')
    expect(root.classList.contains('dark')).toBe(true)
    expect(root.style.colorScheme).toBe('dark')
    expect(root.getAttribute('data-theme-mode')).toBe('light')

    applyRouteTheme(null)
    expect(root.classList.contains('dark')).toBe(false)
    expect(root.style.colorScheme).toBe('light')
  })

  it('keeps the route dark when the user changes theme underneath it', () => {
    applyThemeMode('dark')
    applyRouteTheme('dark')

    expect(applyThemeMode('light')).toBe('light')
    expect(root.classList.contains('dark')).toBe(true)

    applyRouteTheme(null)
    expect(root.classList.contains('dark')).toBe(false)
  })

  it('restores a dark preference chosen while the route override is active', () => {
    applyThemeMode('light')
    applyRouteTheme('dark')
    applyThemeMode('dark')

    applyRouteTheme(null)
    expect(root.classList.contains('dark')).toBe(true)
    expect(root.style.colorScheme).toBe('dark')
  })

  it('reconciles a boot-time dark class when the mounted route is not dark', () => {
    root.setAttribute('data-theme-mode', 'light')
    root.classList.add('dark')
    root.style.colorScheme = 'dark'

    applyRouteTheme(null)
    expect(root.classList.contains('dark')).toBe(false)
    expect(root.style.colorScheme).toBe('light')
  })
})
