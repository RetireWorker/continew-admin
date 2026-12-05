import { beforeEach, describe, expect, it, vi } from 'vitest'

const httpMock = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock('@/lib/http', () => ({ http: httpMock }))

import { listGoviewDatasourceOptions } from '@/lib/api/goview'

describe('goview datasource options', () => {
  beforeEach(() => {
    httpMock.get.mockReset()
  })

  it('reads one page within the 1-100 size range the datasource endpoint accepts', async () => {
    httpMock.get.mockResolvedValue({ list: [], total: 0 })

    await listGoviewDatasourceOptions()

    const [, options] = httpMock.get.mock.calls[0]
    expect(options.query.page).toBe(1)
    expect(options.query.size).toBeGreaterThanOrEqual(1)
    expect(options.query.size).toBeLessThanOrEqual(100)
  })
})
