import { describe, expect, it } from 'vitest'

import { defaultStringifySearch } from '@tanstack/react-router'

import { getRouter } from '@/router'

/** Real snowflake id from the reported report, above `Number.MAX_SAFE_INTEGER`. */
const SNOWFLAKE_ID = '919360639351140369'

function parseLocation(href: string) {
  const [pathname, search = ''] = href.split('?')
  const normalizedSearch = search ? `?${search}` : ''
  const router = getRouter()

  return router.parseLocation({
    href,
    pathname,
    search: normalizedSearch,
    hash: '',
    state: {}
  })
}

describe('router search parsing', () => {
  it.each(['/reports/view', '/reports/design'])('keeps an unquoted snowflake reportId exact on %s', path => {
    const router = getRouter()
    const href = `${path}?reportId=${SNOWFLAKE_ID}`
    const location = router.parseLocation({
      href,
      pathname: path,
      search: `?reportId=${SNOWFLAKE_ID}`,
      hash: '',
      state: {}
    })

    expect(location.search.reportId).toBe(SNOWFLAKE_ID)

    const match = router.matchRoutes(location).find(candidate => candidate.routeId.endsWith(path))
    expect(match?.searchError).toBeUndefined()
    expect(match?.search.reportId).toBe(SNOWFLAKE_ID)
  })

  it('round-trips the id the list link serializes', () => {
    const search = defaultStringifySearch({ reportId: SNOWFLAKE_ID })
    const location = parseLocation(`/reports/view${search}`)

    expect(location.search.reportId).toBe(SNOWFLAKE_ID)
  })

  it('still parses ordinary JSON search values', () => {
    const location = parseLocation('/schedule/log?page=2&pageSize=10&enabled=true&jobName=nightly')

    expect(location.search).toEqual({
      page: 2,
      pageSize: 10,
      enabled: true,
      jobName: 'nightly'
    })
  })
})
