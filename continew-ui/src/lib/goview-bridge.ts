/**
 * postMessage protocol and iframe address rules for the embedded GoView designer.
 *
 * Only the shapes and the trust rules live here: everything is pure so the security-relevant
 * branches (which message is believed, which URL the iframe points at) are unit-testable without
 * a DOM. `@/components/goview-frame` is the single consumer that wires them to an iframe.
 *
 * The token never enters the iframe URL: it travels in `GOVIEW_INIT`, which the parent posts only
 * to the frame it created, after checking where the frame's handshake came from.
 */

/** Messages the GoView frame sends to this page. */
export const GOVIEW_CHILD_MESSAGES = {
  ready: 'GOVIEW_READY',
  authExpired: 'GOVIEW_AUTH_EXPIRED',
  dirty: 'GOVIEW_DIRTY',
  saved: 'GOVIEW_SAVED',
  error: 'GOVIEW_ERROR',
  preview: 'GOVIEW_PREVIEW'
} as const

/** Messages this page sends to the GoView frame. */
export const GOVIEW_PARENT_MESSAGES = {
  init: 'GOVIEW_INIT',
  token: 'GOVIEW_TOKEN',
  logout: 'GOVIEW_LOGOUT'
} as const

/** Editor surface the frame opens: `design` edits the draft, `view` shows the published snapshot. */
export type GoviewMode = 'design' | 'view'

/** Payload the frame needs to authenticate its own runtime calls. */
export interface GoviewInitPayload {
  readonly token: string
  readonly tenantId: string
  readonly userId: string
  readonly mode: GoviewMode
  readonly projectId?: string | number
  readonly apiBase: string
}

/** Frame -> parent message, as received on the window `message` event. */
export type GoviewChildMessage =
  | { readonly type: 'GOVIEW_READY' }
  | { readonly type: 'GOVIEW_AUTH_EXPIRED' }
  | { readonly type: 'GOVIEW_DIRTY'; readonly dirty: boolean }
  | { readonly type: 'GOVIEW_SAVED'; readonly at: string }
  | { readonly type: 'GOVIEW_ERROR'; readonly code: number; readonly message: string }
  | { readonly type: 'GOVIEW_PREVIEW'; readonly projectId: string }

/** GoView is a hash-routed application, so the project id belongs inside the fragment. */
const HASH_PATH: Record<GoviewMode, string> = {
  design: 'chart/home',
  view: 'chart/preview'
}

/** Default deploy shape: GoView sits beside Admin under this sub-path of the same origin. */
export const DEFAULT_GOVIEW_BASE = '/goview/'

/**
 * Joins a base address and a path with exactly one slash between them.
 *
 * Both `VITE_GOVIEW_URL` forms (`https://host/goview` and `https://host/goview/`) are accepted, and
 * an empty base means "same origin", which leaves a root-relative path.
 */
export function joinUrl(base: string, path: string) {
  const trimmed = base.trim().replace(/\/+$/, '')
  const suffix = path.replace(/^\/+/, '')
  return suffix ? `${trimmed}/${suffix}` : `${trimmed}/`
}

/** Reads `VITE_GOVIEW_URL`, falling back to the same-origin sub-path deployment. */
export function goviewBaseFromEnv(base?: string) {
  const value = (base ?? '').trim()
  return value || DEFAULT_GOVIEW_BASE
}

/**
 * Origin the frame must report for its messages to be believed.
 *
 * A root-relative base resolves against `currentOrigin` (the deployment is same-origin). Only an
 * http(s) origin is returned: a `javascript:` or `data:` base parses as a URL but has an opaque
 * origin, and believing the literal `'null'` it reports would let any opaque-origin document drive
 * the bridge. `null` means "believe nothing", which the caller surfaces as a configuration error.
 */
export function goviewOriginOf(base: string, currentOrigin: string): string | null {
  try {
    const url = new URL(joinUrl(base, ''), currentOrigin)
    return url.protocol === 'http:' || url.protocol === 'https:' ? url.origin : null
  } catch {
    return null
  }
}

/**
 * iframe address for one project: `${base}/#/chart/home/{id}` or `${base}/#/chart/preview/{id}`.
 *
 * No credential is added to the query string, so the id can be shared in a link only as far as the
 * backend's own authorization allows.
 */
export function buildGoviewSrc(base: string, mode: GoviewMode, projectId: string | number) {
  const id = encodeURIComponent(String(projectId))
  return `${joinUrl(base, '')}#/${HASH_PATH[mode]}/${id}`
}

/**
 * Prefixes an app path with Vite's deployment base (`/` in dev, `/admin/` behind a sub-path).
 *
 * A root-absolute path would resolve against the origin and drop the sub-path, so a new tab would
 * 404. `BASE_URL` ends with a slash, which is removed here so the joined address never contains `//`.
 */
function withBasePath(path: string) {
  return `${import.meta.env.BASE_URL.replace(/\/+$/, '')}${path}`
}

/**
 * Host preview address for a project: `${BASE_URL}reports/view?reportId={id}`.
 *
 * The preview opens as a separate Admin page in `view` mode, so it needs no GoView token in the URL;
 * `projectId` is escaped because it comes from a frame message. The designer passes `draft` so the
 * preview reads the current draft; the list page omits it and keeps reading the published snapshot.
 */
export function buildGoviewPreviewUrl(projectId: string, scope?: 'draft') {
  const query = `reportId=${encodeURIComponent(projectId)}`
  return withBasePath(`/reports/view?${query}${scope === 'draft' ? '&scope=draft' : ''}`)
}

/**
 * Whether a `message` event may drive the bridge.
 *
 * Both checks are required. `origin` alone is not enough: another frame, window.open'd tab or the
 * top window on the same GoView origin can post to this page, and its payload would then be able to
 * trigger a re-launch. `source` alone is not enough either: an embedded page on an attacker origin
 * keeps its own `MessageEvent.source`. A `null` expected origin (an unparseable base) rejects
 * everything.
 */
export function isGoviewMessage(
  event: Pick<MessageEvent, 'origin' | 'source'>,
  expected: { readonly origin: string | null; readonly source: EventSourceLike | null }
): boolean {
  const { origin, source } = expected

  if (origin === null || source === null) {
    return false
  }

  return event.origin === origin && event.source === source
}

/** The window subset `isGoviewMessage` compares; `MessageEventSource` includes `null`. */
export type EventSourceLike = MessageEventSource | null

/**
 * Parses an untrusted frame payload into a known message.
 *
 * Anything else (a script-injected string, a foreign `type`, a dirty flag that is not a boolean, an
 * empty preview id) returns `null` so the caller ignores it instead of acting on a partial shape.
 */
export function parseGoviewMessage(data: unknown): GoviewChildMessage | null {
  if (typeof data !== 'object' || data === null) {
    return null
  }

  const { type, dirty, at, code, message, projectId } = data as Record<string, unknown>

  switch (type) {
    case GOVIEW_CHILD_MESSAGES.ready:
      return { type: GOVIEW_CHILD_MESSAGES.ready }
    case GOVIEW_CHILD_MESSAGES.authExpired:
      return { type: GOVIEW_CHILD_MESSAGES.authExpired }
    case GOVIEW_CHILD_MESSAGES.dirty:
      return typeof dirty === 'boolean' ? { type: GOVIEW_CHILD_MESSAGES.dirty, dirty } : null
    case GOVIEW_CHILD_MESSAGES.saved:
      return typeof at === 'string' ? { type: GOVIEW_CHILD_MESSAGES.saved, at } : null
    case GOVIEW_CHILD_MESSAGES.error:
      return typeof code === 'number' && typeof message === 'string'
        ? { type: GOVIEW_CHILD_MESSAGES.error, code, message }
        : null
    case GOVIEW_CHILD_MESSAGES.preview:
      return typeof projectId === 'string' && projectId.trim() !== ''
        ? { type: GOVIEW_CHILD_MESSAGES.preview, projectId }
        : null
    default:
      return null
  }
}

/**
 * `GOVIEW_INIT` body for one handshake.
 *
 * `projectId` is dropped when absent rather than sent as `undefined` (which JSON.stringify would
 * remove anyway, but the frame receives a plain object over the structured clone, not JSON).
 */
export function buildGoviewInit(payload: GoviewInitPayload): Record<string, unknown> {
  const body: Record<string, unknown> = {
    type: GOVIEW_PARENT_MESSAGES.init,
    token: payload.token,
    tenantId: payload.tenantId,
    userId: payload.userId,
    mode: payload.mode,
    apiBase: payload.apiBase
  }

  if (payload.projectId !== undefined && payload.projectId !== null && payload.projectId !== '') {
    body.projectId = String(payload.projectId)
  }

  return body
}
