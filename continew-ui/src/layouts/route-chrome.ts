import { useMatches } from '@tanstack/react-router'

/**
 * Route metadata the application shell reads through `staticData`.
 *
 * Keeping it outside `createFileRoute` lets a leaf route declare its shell needs without the
 * layout importing that route.
 */
export interface AppRouteStaticData {
  /** `bare` removes the admin frame: no sidebar, header, tab bar, footer or content padding. */
  readonly chrome?: 'bare'
}

/** Pure check shared by the shell hook and its tests. */
export function hasBareChrome(matches: readonly { readonly staticData?: unknown }[]): boolean {
  return matches.some(match => (match.staticData as AppRouteStaticData | undefined)?.chrome === 'bare')
}

/** Whether the active route tree asked to render without the admin frame. */
export function useBareChrome(): boolean {
  return useMatches({ select: matches => hasBareChrome(matches) })
}
