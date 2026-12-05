import { useRouterState } from '@tanstack/react-router'

import { normalizePathname } from '@/lib/preferences/route-theme'

export { normalizePathname }

/**
 * Route metadata the application shell reads through `staticData`.
 *
 * Keeping it outside `createFileRoute` lets a leaf route declare its shell needs without the
 * layout importing that route.
 */
export interface AppRouteStaticData {
  /** `bare` removes the admin frame: no sidebar, header, tab bar, footer or content padding. */
  readonly chrome?: 'bare'
  /** Forces the dark palette for this route, independent of the signed-in user's theme. */
  readonly theme?: 'dark'
  /** Lets the page request the same chrome-less shell as `bare` at runtime. */
  readonly immersive?: boolean
}

/** Pure check shared by the shell hook and its tests. */
export function hasBareChrome(matches: readonly { readonly staticData?: unknown }[]): boolean {
  return matches.some(match => (match.staticData as AppRouteStaticData | undefined)?.chrome === 'bare')
}

/** Whether the active route tree asked for a fixed dark palette. */
export function hasDarkTheme(matches: readonly { readonly staticData?: unknown }[]): boolean {
  return matches.some(match => (match.staticData as AppRouteStaticData | undefined)?.theme === 'dark')
}

/** Whether the active route tree opted into a page-controlled immersive shell. */
export function hasImmersiveChrome(matches: readonly { readonly staticData?: unknown }[]): boolean {
  return matches.some(match => (match.staticData as AppRouteStaticData | undefined)?.immersive === true)
}

/**
 * Route metadata belongs to the presented match. While a navigation is pending the previous page
 * is still on screen, so its shell stays; once idle, a stale leaf must not outlive its page.
 */
export function hasCurrentRouteChrome(
  matches: readonly { readonly staticData?: unknown; readonly pathname?: string }[],
  pathname: string,
  check: (matches: readonly { readonly staticData?: unknown }[]) => boolean,
  pending = false
) {
  const currentPathname = matches.at(-1)?.pathname
  return (
    currentPathname !== undefined &&
    (pending || normalizePathname(currentPathname) === normalizePathname(pathname)) &&
    check(matches)
  )
}

function useRouteChrome(check: (matches: readonly { readonly staticData?: unknown }[]) => boolean) {
  return useRouterState({
    select: state => hasCurrentRouteChrome(state.matches, state.location.pathname, check, state.status === 'pending')
  })
}

/** Whether the active route tree asked to render without the admin frame. */
export function useBareChrome(): boolean {
  return useRouteChrome(hasBareChrome)
}

export function useDarkTheme(): boolean {
  return useRouteChrome(hasDarkTheme)
}

export function useImmersiveChrome(): boolean {
  return useRouteChrome(hasImmersiveChrome)
}
