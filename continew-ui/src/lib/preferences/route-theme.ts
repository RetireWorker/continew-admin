/** Routes whose shell is dark before React mounts; keep in sync with their route staticData. */
export const DARK_ROUTE_PATHS = ['/reports/design'] as const

export const DESIGN_ROUTE_STATIC_DATA = { theme: 'dark', immersive: true } as const

export function normalizePathname(pathname: string): string {
  if (pathname === '/') return pathname
  return pathname.replace(/\/+$/, '') || '/'
}

export function isDarkRoutePath(pathname: string): boolean {
  const normalized = normalizePathname(pathname)
  return DARK_ROUTE_PATHS.some(path => normalizePathname(path) === normalized)
}
