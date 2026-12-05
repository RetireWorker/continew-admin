import { afterEach, describe, expect, it, vi } from 'vitest'

import {
  buildGoviewInit,
  buildGoviewPreviewUrl,
  buildGoviewSrc,
  GOVIEW_PARENT_MESSAGES,
  goviewBaseFromEnv,
  goviewOriginOf,
  isGoviewMessage,
  joinUrl,
  parseGoviewMessage
} from '@/lib/goview-bridge'

const ADMIN_ORIGIN = 'https://admin.example.com'
const CHILD_WINDOW = { name: 'goview-frame' } as unknown as MessageEventSource
/** Fixture only: the bridge forwards whatever string the launch endpoint returned. */
const FAKE_TOKEN = 'fake-goview-token'

afterEach(() => {
  vi.unstubAllEnvs()
})

describe('joinUrl', () => {
  it('keeps exactly one slash between base and path', () => {
    expect(joinUrl('https://host/goview', '/api/x')).toBe('https://host/goview/api/x')
    expect(joinUrl('https://host/goview/', '/api/x')).toBe('https://host/goview/api/x')
    expect(joinUrl('https://host/goview///', 'api/x')).toBe('https://host/goview/api/x')
  })

  it('leaves a same-origin base root-relative', () => {
    expect(joinUrl('', 'api/x')).toBe('/api/x')
    expect(joinUrl('/goview/', '')).toBe('/goview/')
  })
})

describe('goviewBaseFromEnv', () => {
  it('falls back to the same-origin sub-path when unconfigured', () => {
    expect(goviewBaseFromEnv(undefined)).toBe('/goview/')
    expect(goviewBaseFromEnv('   ')).toBe('/goview/')
    expect(goviewBaseFromEnv('https://goview.example.com')).toBe('https://goview.example.com')
  })
})

describe('buildGoviewSrc', () => {
  it('builds the design hash route for a project', () => {
    expect(buildGoviewSrc('/goview/', 'design', 42)).toBe('/goview/#/chart/home/42')
    expect(buildGoviewSrc('https://gv.example.com/goview', 'design', '42')).toBe(
      'https://gv.example.com/goview/#/chart/home/42'
    )
  })

  it('builds the preview hash route for a project', () => {
    expect(buildGoviewSrc('/goview/', 'view', 42)).toBe('/goview/#/chart/preview/42')
  })

  it('never places a credential in the address and escapes the id', () => {
    const src = buildGoviewSrc('/goview/', 'design', '../x?y=1#z')

    expect(src).toBe('/goview/#/chart/home/..%2Fx%3Fy%3D1%23z')
    expect(src).not.toMatch(/token|authorization/i)
  })
})

describe('buildGoviewPreviewUrl', () => {
  it('points at the host preview page without a token in the address', () => {
    expect(buildGoviewPreviewUrl('42')).toBe('/reports/view?reportId=42')
    expect(buildGoviewPreviewUrl('../x?y=1#z')).toBe('/reports/view?reportId=..%2Fx%3Fy%3D1%23z')
    expect(buildGoviewPreviewUrl('42')).not.toMatch(/token|authorization/i)
    expect(buildGoviewPreviewUrl('42')).not.toContain('//')
  })

  it('marks designer previews as draft scope', () => {
    expect(buildGoviewPreviewUrl('42', 'draft')).toBe('/reports/view?reportId=42&scope=draft')
    expect(buildGoviewPreviewUrl('../x?y=1#z', 'draft')).toBe('/reports/view?reportId=..%2Fx%3Fy%3D1%23z&scope=draft')
    expect(buildGoviewPreviewUrl('42', 'draft')).not.toMatch(/token|authorization/i)
  })

  it('keeps the deployed sub-path in the preview address', () => {
    vi.stubEnv('BASE_URL', '/admin/')

    expect(buildGoviewPreviewUrl('42')).toBe('/admin/reports/view?reportId=42')
    expect(buildGoviewPreviewUrl('../x?y=1#z')).toBe('/admin/reports/view?reportId=..%2Fx%3Fy%3D1%23z')
    expect(buildGoviewPreviewUrl('42', 'draft')).toBe('/admin/reports/view?reportId=42&scope=draft')
    expect(buildGoviewPreviewUrl('42')).not.toContain('//')
  })
})

describe('goviewOriginOf', () => {
  it('resolves a root-relative base to the current origin', () => {
    expect(goviewOriginOf('/goview/', ADMIN_ORIGIN)).toBe(ADMIN_ORIGIN)
  })

  it('keeps a cross-origin base on its own origin', () => {
    expect(goviewOriginOf('https://goview.example.com/app/', ADMIN_ORIGIN)).toBe('https://goview.example.com')
  })

  it('returns null instead of guessing for a base that is not a URL', () => {
    expect(goviewOriginOf('javascript:alert(1)', ADMIN_ORIGIN)).toBeNull()
  })
})

describe('isGoviewMessage', () => {
  const expected = { origin: 'https://goview.example.com', source: CHILD_WINDOW }

  it('accepts only the frame it created, on the expected origin', () => {
    expect(isGoviewMessage({ origin: expected.origin, source: CHILD_WINDOW }, expected)).toBe(true)
  })

  it('rejects another origin even when the window matches', () => {
    expect(isGoviewMessage({ origin: ADMIN_ORIGIN, source: CHILD_WINDOW }, expected)).toBe(false)
  })

  it('rejects another window even when the origin matches', () => {
    const other = { name: 'other-frame' } as unknown as MessageEventSource

    expect(isGoviewMessage({ origin: expected.origin, source: other }, expected)).toBe(false)
    // A top-window or popup message arrives with a different source; it must not trigger a re-launch.
    expect(isGoviewMessage({ origin: expected.origin, source: null }, expected)).toBe(false)
  })

  it('rejects everything when the base gave no origin or the frame is gone', () => {
    expect(
      isGoviewMessage({ origin: ADMIN_ORIGIN, source: CHILD_WINDOW }, { origin: null, source: CHILD_WINDOW })
    ).toBe(false)
    expect(
      isGoviewMessage({ origin: ADMIN_ORIGIN, source: CHILD_WINDOW }, { origin: ADMIN_ORIGIN, source: null })
    ).toBe(false)
  })
})

describe('parseGoviewMessage', () => {
  it('parses the known frame-to-parent messages', () => {
    expect(parseGoviewMessage({ type: 'GOVIEW_READY' })).toEqual({ type: 'GOVIEW_READY' })
    expect(parseGoviewMessage({ type: 'GOVIEW_AUTH_EXPIRED' })).toEqual({ type: 'GOVIEW_AUTH_EXPIRED' })
    expect(parseGoviewMessage({ type: 'GOVIEW_DIRTY', dirty: true })).toEqual({ type: 'GOVIEW_DIRTY', dirty: true })
    expect(parseGoviewMessage({ type: 'GOVIEW_SAVED', at: '2026-12-04 10:00:00' })).toEqual({
      type: 'GOVIEW_SAVED',
      at: '2026-12-04 10:00:00'
    })
    expect(parseGoviewMessage({ type: 'GOVIEW_ERROR', code: 413, message: '内容过大' })).toEqual({
      type: 'GOVIEW_ERROR',
      code: 413,
      message: '内容过大'
    })
    expect(parseGoviewMessage({ type: 'GOVIEW_PREVIEW', projectId: '42' })).toEqual({
      type: 'GOVIEW_PREVIEW',
      projectId: '42'
    })
  })

  it('accepts a preview id only when it is a non-empty string', () => {
    for (const projectId of ['', '   ', 42, null, undefined, true, {}]) {
      expect(parseGoviewMessage({ type: 'GOVIEW_PREVIEW', projectId })).toBeNull()
    }
    expect(parseGoviewMessage({ type: 'GOVIEW_PREVIEW' })).toBeNull()
  })

  it('ignores payloads that are not a known message shape', () => {
    for (const data of [undefined, null, 'GOVIEW_READY', 1, [], {}, { type: 1 }, { type: 'unknown' }]) {
      expect(parseGoviewMessage(data)).toBeNull()
    }
  })

  it('ignores a known type whose payload field is the wrong type', () => {
    // A truthy string must not be read as "unsaved work" (which would arm the leave guard).
    expect(parseGoviewMessage({ type: 'GOVIEW_DIRTY', dirty: 'yes' })).toBeNull()
    expect(parseGoviewMessage({ type: 'GOVIEW_DIRTY' })).toBeNull()
    expect(parseGoviewMessage({ type: 'GOVIEW_SAVED' })).toBeNull()
    expect(parseGoviewMessage({ type: 'GOVIEW_ERROR', code: '413', message: 'x' })).toBeNull()
  })
})

describe('buildGoviewInit', () => {
  it('carries the handshake payload the frame needs', () => {
    expect(
      buildGoviewInit({
        token: FAKE_TOKEN,
        tenantId: '0',
        userId: '1',
        mode: 'design',
        projectId: 42,
        apiBase: '/api/goview/runtime'
      })
    ).toEqual({
      type: GOVIEW_PARENT_MESSAGES.init,
      token: FAKE_TOKEN,
      tenantId: '0',
      userId: '1',
      mode: 'design',
      projectId: '42',
      apiBase: '/api/goview/runtime'
    })
  })

  it('omits the project slot rather than sending an empty one', () => {
    const init = buildGoviewInit({
      token: 't',
      tenantId: '0',
      userId: '1',
      mode: 'view',
      projectId: '',
      apiBase: '/api/goview/runtime'
    })

    expect('projectId' in init).toBe(false)
  })
})
