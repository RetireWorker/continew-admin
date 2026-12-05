import type { ResolvedThemeMode, ThemeMode } from './theme'

/** The `<html>` subset these helpers touch; tests can pass a lighter stand-in. */
export type ThemeTarget = Pick<HTMLElement, 'classList' | 'style' | 'setAttribute' | 'getAttribute'>

type RouteTheme = 'dark' | null

let userResolvedThemeMode: ResolvedThemeMode | null = null
let routeTheme: RouteTheme = null

export function resolveThemeMode(mode: ThemeMode): ResolvedThemeMode {
  if (mode === 'system') {
    const prefersDark = typeof window !== 'undefined' && window.matchMedia?.('(prefers-color-scheme: dark)')?.matches
    return prefersDark ? 'dark' : 'light'
  }
  return mode === 'dark' ? 'dark' : 'light'
}

function readUserThemeMode(root: ThemeTarget): ThemeMode {
  const mode = root.getAttribute('data-theme-mode')
  return mode === 'light' || mode === 'dark' || mode === 'system'
    ? mode
    : root.classList.contains('dark')
      ? 'dark'
      : 'light'
}

function currentUserResolvedThemeMode(root: ThemeTarget): ResolvedThemeMode {
  if (userResolvedThemeMode) return userResolvedThemeMode
  const resolved = resolveThemeMode(readUserThemeMode(root))
  userResolvedThemeMode = resolved
  return resolved
}

function syncThemeClass(root: ThemeTarget) {
  const effective = routeTheme ?? currentUserResolvedThemeMode(root)
  root.classList.toggle('dark', effective === 'dark')
  root.style.colorScheme = effective
}

/** Avoid animating the palette while a navigation swaps it; one frame hides the swap. */
function withThemeTransitionGuard(root: ThemeTarget, update: () => void) {
  root.classList.add('disable-transitions')
  update()

  const removeGuard = () => root.classList.remove('disable-transitions')
  if (typeof requestAnimationFrame === 'function') requestAnimationFrame(removeGuard)
  else removeGuard()
}

export function applyThemeMode(mode: ThemeMode, root: ThemeTarget = document.documentElement): ResolvedThemeMode {
  const resolved = resolveThemeMode(mode)
  userResolvedThemeMode = resolved
  root.setAttribute('data-theme-mode', mode)
  withThemeTransitionGuard(root, () => syncThemeClass(root))
  return resolved
}

/**
 * Applies a route-owned palette on `<html>` so portalled layers and native controls inherit it.
 * `null` hands the class back to the signed-in user's saved theme. It always reconciles because the
 * boot script may already have painted this route dark before route metadata was available.
 */
export function applyRouteTheme(theme: RouteTheme, root: ThemeTarget = document.documentElement) {
  routeTheme = theme
  withThemeTransitionGuard(root, () => syncThemeClass(root))
}

export function subscribeToSystemTheme(onChange: (mode: ResolvedThemeMode) => void): () => void {
  const media = window.matchMedia?.('(prefers-color-scheme: dark)')
  if (!media) return () => undefined

  const listener = (event: MediaQueryListEvent) => {
    onChange(event.matches ? 'dark' : 'light')
  }

  media.addEventListener('change', listener)

  return () => {
    media.removeEventListener('change', listener)
  }
}
