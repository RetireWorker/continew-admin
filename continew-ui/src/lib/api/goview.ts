import { http } from '@/lib/http'
import type { PageResp } from '@/lib/api/types'

/**
 * Admin-side GoView contract (`/api/goview/admin`).
 *
 * These calls answer with ContiNew's unified envelope and therefore run through `@/lib/http`,
 * unlike the GoView runtime API (`/api/goview/runtime`), which the iframe itself calls with its own
 * short-lived token and `{code, message, data}` shape. The host never touches the runtime paths.
 */

/** Editor mode granted by a launch: `design` edits the draft, `view` opens the published snapshot. */
export type GoviewLaunchMode = 'design' | 'view'

/** `-1` unpublished, `1` published — the same encoding the GoView front end uses. */
export type GoviewProjectState = -1 | 1

/**
 * `POST /goview/admin/launch` response: a Goview-scoped token for one project and mode.
 *
 * `expiresIn` is seconds (~900). The token is handed to the iframe over postMessage only: it must
 * not be put in the iframe URL, persisted, or logged.
 */
export interface GoviewLaunchResp {
  token: string
  expiresIn: number
  tenantId: string | number
  userId: string | number
  mode: GoviewLaunchMode
  projectId: string | number | null
}

/** One row of `GET /goview/admin/projects`. */
export interface GoviewProjectResp {
  id: string | number
  projectName: string
  state: GoviewProjectState
  /** `yyyy-MM-dd HH:mm:ss`. */
  createTime: string | null
  /** Thumbnail produced by the designer; empty until the project is first saved from GoView. */
  indexImage: string | null
  /** `yyyy-MM-dd HH:mm:ss`. */
  updateTime: string | null
  createUserId: string | number | null
  remarks: string | null
  /**
   * Incremented by every publish, so the list can show which snapshot preview is serving.
   *
   * Optional because the v2 plan's `ProjectItem` lists it only for the runtime API; the admin row
   * shape must add it (or the host stops displaying it).
   */
  publishedVersion?: number | null
}

export type GoviewProjectPageQuery = {
  page: number
  size: number
  /** Keyword matched against the project name (and remarks) by the backend. */
  keywords?: string
  state?: GoviewProjectState
  sort?: string
}

export interface GoviewLaunchReq {
  mode: GoviewLaunchMode
  /** Omitted to obtain a token for creating a project; the backend rejects an id outside the tenant. */
  projectId?: string | number
}

/** Exchanges the Admin session for the short-lived token the iframe authenticates with. */
export function launchGoview(body: GoviewLaunchReq, signal?: AbortSignal) {
  return http.post<GoviewLaunchResp>('/goview/admin/launch', body, { signal })
}

/** One page of projects in the current tenant. */
export function listGoviewProjects(query: GoviewProjectPageQuery, signal?: AbortSignal) {
  return http.get<PageResp<GoviewProjectResp>>('/goview/admin/projects', { query, signal })
}

/**
 * Publishes a project (`state = 1` snapshot of the draft).
 *
 * The v2 plan defines only `POST /projects/{id}/unpublish` on the admin side; publishing is otherwise
 * a designer action through the runtime API. This path mirrors the unpublish one so the list page can
 * offer both, and needs the backend to add the matching endpoint.
 */
export function publishGoviewProject(id: string | number) {
  return http.post<void>(`/goview/admin/projects/${encodeURIComponent(String(id))}/publish`)
}

/** Withdraws a published project; the published snapshot is kept, only `state` changes. */
export function unpublishGoviewProject(id: string | number) {
  return http.post<void>(`/goview/admin/projects/${encodeURIComponent(String(id))}/unpublish`)
}

/** Deletes one project (logical delete, so the row keeps its history for the tenant). */
export function deleteGoviewProject(id: string | number) {
  return http.del<void>(`/goview/admin/projects/${encodeURIComponent(String(id))}`)
}

/** Permission codes of the report screens, from the plan's menu table. */
export const GOVIEW_PERMISSIONS = {
  list: 'report:goview:list',
  design: 'report:goview:design',
  view: 'report:goview:view',
  publish: 'report:goview:publish',
  delete: 'report:goview:delete'
} as const

export { goviewKeys } from '@/lib/query-keys'
