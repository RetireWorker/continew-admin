import { http } from '@/lib/http'
import { normalizeGoviewCategoryTree } from '@/lib/goview-category'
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

/** Data scope granted by a launch: `draft` reads the current draft without write access. */
export type GoviewLaunchScope = GoviewLaunchMode | 'draft'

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
  /** 分类 ID；`null` 表示未分类。雪花 ID 以字符串传递，避免超出 JS 安全整数范围。 */
  categoryId: string | null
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
  /** `0` 表示未分类；不传表示全部；正数分类包含其全部子孙分类。 */
  categoryId?: string
}

/** 分类所属业务；读取分类树时跟随所在页面的列表权限。 */
export type GoviewCategoryBizType = 'report' | 'dataset'

/**
 * 分类树节点。
 *
 * 后端已按 `sort`、`id` 升序返回，但 id 与 parentId 仍统一为字符串：雪花 ID 一旦转成
 * JS `Number` 就会丢精度，后续的移动、过滤都会指向错误节点。
 */
export interface GoviewCategoryNode {
  id: string
  bizType: GoviewCategoryBizType
  /** 根分类固定为 `"0"`。 */
  parentId: string
  name: string
  sort: number
  children: GoviewCategoryNode[]
}

export interface GoviewCategoryCreateReq {
  bizType: GoviewCategoryBizType
  /** 省略时为根分类。 */
  parentId?: string
  name: string
  sort?: number
}

export interface GoviewCategoryUpdateReq {
  /** 每次修改都必须传名称。 */
  name: string
  /** 省略/null 表示不移动；`"0"` 表示移动到根分类。 */
  parentId?: string | null
  /** 省略/null 表示不修改排序。 */
  sort?: number | null
}

/** 修改报表基本信息；`categoryId` 为 `"0"` 时清空为未分类，省略/null 不修改。 */
export interface GoviewProjectUpdateReq {
  projectName?: string
  indexImage?: string
  remarks?: string
  categoryId?: string | null
}

/** 新建报表；`categoryId` 省略或为 `"0"` 时归入未分类。 */
export interface GoviewProjectCreateReq {
  projectName: string
  indexImage?: string
  remarks?: string
  categoryId?: string | null
}

export interface GoviewProjectCreateResp {
  id: string
}

export interface GoviewLaunchReq {
  mode: GoviewLaunchMode
  /** Omitted unless the caller needs a read-only draft token; defaults to the mode. */
  scope?: GoviewLaunchScope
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

/** Creates a project in the current tenant and returns its string id wrapped in the API envelope. */
export function createGoviewProject(body: GoviewProjectCreateReq) {
  return http.post<GoviewProjectCreateResp>('/goview/admin/projects', body)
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

/** 修改报表基本信息与分类。 */
export function updateGoviewProject(id: string | number, body: GoviewProjectUpdateReq) {
  return http.put<void>(`/goview/admin/projects/${encodeURIComponent(String(id))}`, body)
}

/**
 * 分类树。
 *
 * 返回前统一做一次扁平化重建：保证 id/parentId 是字符串、同级按 `sort` 与 `id` 升序，
 * 即使后端树里出现乱序或多余字段，页面拿到的结构也一致。
 */
export async function listGoviewCategories(bizType: GoviewCategoryBizType, signal?: AbortSignal) {
  const nodes = await http.get<GoviewCategoryNode[]>('/goview/admin/categories', {
    query: { bizType },
    signal
  })
  return normalizeGoviewCategoryTree(nodes)
}

export function createGoviewCategory(body: GoviewCategoryCreateReq) {
  return http.post<string>('/goview/admin/categories', body)
}

export function updateGoviewCategory(id: string, body: GoviewCategoryUpdateReq) {
  return http.put<void>(`/goview/admin/categories/${encodeURIComponent(id)}`, body)
}

/** 删除分类；存在子分类或仍被报表/数据集引用时由后端拒绝。 */
export function deleteGoviewCategory(id: string) {
  return http.del<void>(`/goview/admin/categories/${encodeURIComponent(id)}`)
}

/** Permission codes of the report screens, from the plan's menu table. */
export const GOVIEW_PERMISSIONS = {
  list: 'report:goview:list',
  create: 'report:goview:create',
  design: 'report:goview:design',
  view: 'report:goview:view',
  publish: 'report:goview:publish',
  delete: 'report:goview:delete',
  datasourceList: 'report:goview:datasource:list',
  datasourceCreate: 'report:goview:datasource:create',
  datasourceEdit: 'report:goview:datasource:edit',
  datasourceDelete: 'report:goview:datasource:delete',
  datasourceTest: 'report:goview:datasource:test',
  datasetList: 'report:goview:dataset:list',
  datasetCreate: 'report:goview:dataset:create',
  datasetEdit: 'report:goview:dataset:edit',
  datasetDelete: 'report:goview:dataset:delete',
  categoryCreate: 'report:goview:category:create',
  categoryUpdate: 'report:goview:category:update',
  categoryDelete: 'report:goview:category:delete'
} as const

/**
 * Permission required by one launch.
 *
 * A draft preview reads the draft with a read-only token, but it is still a designer-only surface:
 * the token scope maps to `report:goview:design`, never the published-view permission.
 */
export function goviewLaunchPermission(mode: GoviewLaunchMode, scope?: GoviewLaunchScope) {
  const effective = scope ?? mode
  return effective === 'view' ? GOVIEW_PERMISSIONS.view : GOVIEW_PERMISSIONS.design
}

/** `DisEnableStatusEnum` as the two GoView admin tables store it: 1 启用, 2 停用. */
export type GoviewStatus = 1 | 2

/** Supported external database types; the server fixes the driver class for each one. */
export type GoviewDbType = 'MYSQL' | 'POSTGRESQL' | 'ORACLE' | 'DM'

/** db_type → display name and the only accepted JDBC URL prefix (plan §4.3). */
export const GOVIEW_DB_TYPE_OPTIONS: ReadonlyArray<{
  value: GoviewDbType
  label: string
  urlPrefix: string
}> = [
  { value: 'MYSQL', label: 'MySQL', urlPrefix: 'jdbc:mysql://' },
  { value: 'POSTGRESQL', label: 'PostgreSQL', urlPrefix: 'jdbc:postgresql://' },
  { value: 'ORACLE', label: 'Oracle', urlPrefix: 'jdbc:oracle:thin:@' },
  { value: 'DM', label: '达梦', urlPrefix: 'jdbc:dm://' }
]

/** db_type → the label the screens show, derived from the same table the dropdown renders. */
export const GOVIEW_DB_TYPE_LABELS: Record<GoviewDbType, string> = Object.fromEntries(
  GOVIEW_DB_TYPE_OPTIONS.map(option => [option.value, option.label])
) as Record<GoviewDbType, string>

/** JDBC parameters that enable deserialization or local file reads; the server rejects them too. */
export const GOVIEW_JDBC_DANGEROUS_PARAM_PATTERN =
  /(allowLoadLocalInfile|allowUrlInLocalInfile|autoDeserialize|allowLoadLocalInfileInPath)/i

/** One row of `GET /goview/admin/datasources`; a password is never returned, only `hasPassword`. */
export interface GoviewDatasourceResp {
  id: string | number
  name: string
  code: string
  dbType: GoviewDbType
  jdbcUrl: string
  username: string
  /** Whether a password is stored; an edit with a blank password keeps it. */
  hasPassword?: boolean | null
  poolSize: number
  queryTimeout: number
  status: GoviewStatus
  remarks: string | null
  /** `yyyy-MM-dd HH:mm:ss`. */
  createTime: string | null
  updateTime: string | null
}

export type GoviewDatasourcePageQuery = {
  page: number
  size: number
  /** Keyword matched against the datasource name and code by the backend. */
  keywords?: string
  dbType?: GoviewDbType
  status?: GoviewStatus
}

/**
 * Body of `POST /goview/admin/datasources` and `PUT /goview/admin/datasources/{id}`.
 *
 * `password` is RSA-encrypted by the caller (same transport as `storage.secretKey`) and omitted on an
 * update to keep the stored one; a create must carry it.
 */
export type GoviewDatasourceReq = {
  name: string
  code: string
  dbType: GoviewDbType
  jdbcUrl: string
  username: string
  /** `encryptByRsa(明文)`; the server decrypts and re-encrypts with `@FieldEncrypt` for storage. */
  password?: string
  poolSize: number
  queryTimeout: number
  status: GoviewStatus
  remarks?: string | null
}

/** One page of datasources in the current tenant. */
export function listGoviewDatasources(query: GoviewDatasourcePageQuery, signal?: AbortSignal) {
  return http.get<PageResp<GoviewDatasourceResp>>('/goview/admin/datasources', { query, signal })
}

export function createGoviewDatasource(body: GoviewDatasourceReq) {
  return http.post<string | number>('/goview/admin/datasources', body)
}

export function updateGoviewDatasource(id: string | number, body: GoviewDatasourceReq) {
  return http.put<void>(`/goview/admin/datasources/${encodeURIComponent(String(id))}`, body)
}

/** Deletes one datasource; the backend rejects the call while datasets still reference it. */
export function deleteGoviewDatasource(id: string | number) {
  return http.del<void>(`/goview/admin/datasources/${encodeURIComponent(String(id))}`)
}

/** Body of `POST /goview/admin/datasources/test`: the create form, plus the row id when editing. */
export type GoviewDatasourceTestReq = GoviewDatasourceReq & {
  /** Lets the server fall back to the stored password when the field was left blank. */
  datasourceId?: string | number
}

/**
 * `POST /goview/admin/datasources/test` response.
 *
 * A failed connection is *not* an error envelope: the server answers `R.ok({success, message})`, so
 * the HTTP layer cannot detect it. Callers must check `success` and show `message` themselves.
 */
export interface GoviewTestConnectionResp {
  success: boolean
  message: string
}

/** Opens a real connection to the form's configuration (5s timeout on the server), saved or unsaved. */
export function testGoviewDatasource(body: GoviewDatasourceTestReq) {
  return http.post<GoviewTestConnectionResp>('/goview/admin/datasources/test', body)
}

/**
 * Shared decision point for both 测试连接 entry points.
 *
 * The HTTP layer only rejects error envelopes, so a business failure (`success: false`) must be
 * turned into a failure toast here. Success callbacks — which set the "已验证" marker in the form —
 * only run when the server actually reported success.
 */
export async function runGoviewTestConnection(
  body: GoviewDatasourceTestReq,
  hooks: { onSuccess: () => void; onFailure: (message: string) => void }
): Promise<{ tested: boolean }> {
  let result: GoviewTestConnectionResp | null
  try {
    result = await testGoviewDatasource(body)
  } catch {
    // A real error envelope was already toasted by the HTTP layer; do not report it twice.
    return { tested: false }
  }

  if (result?.success !== true) {
    hooks.onFailure(result?.message || '连接失败，请检查连接配置')
    return { tested: false }
  }

  hooks.onSuccess()
  return { tested: true }
}

/**
 * Datasources for the dataset screen's dropdown.
 *
 * Plan §6.1 has no non-paged option endpoint, so this reads one large page of the list API and hands
 * back the page, letting the screen notice that `total` exceeded it. Disabled rows are included: a
 * dataset may already point at one, and the form must still label it.
 */
export function listGoviewDatasourceOptions(signal?: AbortSignal) {
  return http.get<PageResp<GoviewDatasourceResp>>('/goview/admin/datasources', {
    query: { page: 1, size: DATASOURCE_OPTION_PAGE_SIZE },
    signal
  })
}

/**
 * Size of the single page the dropdown reads; beyond it the screen says the list is capped. Kept
 * within the 1-100 range of `GoviewDataSourceQuery.size`, or the list endpoint rejects the request.
 */
export const DATASOURCE_OPTION_PAGE_SIZE = 100

/** Parameter value types the dataset executor binds; sent to the backend as the param's `type`. */
export type GoviewDatasetParamType = 'STRING' | 'NUMBER' | 'BOOLEAN' | 'DATE'

export const GOVIEW_PARAM_TYPE_OPTIONS: ReadonlyArray<{ value: GoviewDatasetParamType; label: string }> = [
  { value: 'STRING', label: '字符串' },
  { value: 'NUMBER', label: '数值' },
  { value: 'BOOLEAN', label: '布尔' },
  { value: 'DATE', label: '日期' }
]

/**
 * One entry of the dataset request/response `params` array, matching `GoviewDatasetParamReq`.
 *
 * The backend owns the `params_json` column and serializes this shape itself; the wire field is
 * `defaultValue`, not `default`.
 */
export interface GoviewDatasetParam {
  name: string
  type: GoviewDatasetParamType
  required: boolean
  /** Kept as text on the wire; the executor casts it per `type`. */
  defaultValue?: string | null
}

/**
 * Normalizes the `params` array returned by the backend.
 *
 * The array comes from a free-text column, so a hand-edited or legacy row must not break the list
 * page: unusable entries are dropped instead of throwing.
 */
export function toGoviewDatasetParams(params: unknown): GoviewDatasetParam[] {
  if (!Array.isArray(params)) {
    return []
  }

  return params.flatMap((item): GoviewDatasetParam[] => {
    if (typeof item !== 'object' || item === null) {
      return []
    }

    const record = item as Record<string, unknown>
    const name = typeof record.name === 'string' ? record.name.trim() : ''
    if (!name) {
      return []
    }

    return [
      {
        name,
        type: isGoviewParamType(record.type) ? record.type : 'STRING',
        required: record.required === true,
        defaultValue:
          record.defaultValue === null || record.defaultValue === undefined ? null : String(record.defaultValue)
      }
    ]
  })
}

function isGoviewParamType(value: unknown): value is GoviewDatasetParamType {
  return value === 'STRING' || value === 'NUMBER' || value === 'BOOLEAN' || value === 'DATE'
}

/** The `:name` placeholders a SQL text actually uses, in order of appearance, de-duplicated. */
export function extractGoviewSqlPlaceholders(sqlText: string): string[] {
  const names: string[] = []
  const pattern = /:([A-Za-z_][A-Za-z0-9_]*)/g
  let match: RegExpExecArray | null

  while ((match = pattern.exec(sqlText)) !== null) {
    const name = match[1]
    if (name && !names.includes(name)) {
      names.push(name)
    }
  }

  return names
}

/** One row of `GET /goview/admin/datasets`. */
export interface GoviewDatasetResp {
  id: string | number
  /** 分类 ID；`null` 表示未分类。 */
  categoryId: string | null
  datasourceId: string | number
  /** Joined display name; the row remains usable when the backend omits it. */
  datasourceName?: string | null
  code: string
  name: string
  sqlText: string
  /** Declared parameters; the backend serializes them into `params_json` itself. */
  params: GoviewDatasetParam[] | null
  maxRows: number
  cacheSeconds: number
  status: GoviewStatus
  remarks: string | null
  createTime: string | null
  updateTime: string | null
}

export type GoviewDatasetPageQuery = {
  page: number
  size: number
  keywords?: string
  datasourceId?: string | number
  status?: GoviewStatus
  /** `0` 表示未分类；不传表示全部；正数分类包含其全部子孙分类。 */
  categoryId?: string
}

/** Body of `POST/PUT /goview/admin/datasets`; field names mirror the backend DTO verbatim. */
export type GoviewDatasetReq = {
  datasourceId: string | number
  code: string
  name: string
  sqlText: string
  params: GoviewDatasetParam[]
  maxRows: number
  cacheSeconds: number
  status: GoviewStatus
  remarks?: string | null
  /** 创建时省略/null/`"0"` 为未分类；修改时省略/null 不修改，`"0"` 清空。 */
  categoryId?: string | null
}

/** One preview/execution result row; keys are the SELECT column labels. */
export type GoviewDatasetRow = Record<string, unknown>

/** One preview column descriptor; `type` is the JDBC type label the server reports. */
export interface GoviewDatasetPreviewColumn {
  name: string
  type?: string | null
}

/**
 * `POST /goview/admin/datasets/{id}/preview` payload.
 *
 * `columns` is present even when the query returned no rows, so the table can still draw its header.
 * This differs from the runtime `/dataset/{code}` envelope, which is GoView's concern and returns rows
 * only.
 */
export interface GoviewDatasetPreviewResp {
  columns: GoviewDatasetPreviewColumn[] | null
  rows: GoviewDatasetRow[] | null
}

/** One page of datasets in the current tenant. */
export function listGoviewDatasets(query: GoviewDatasetPageQuery, signal?: AbortSignal) {
  return http.get<PageResp<GoviewDatasetResp>>('/goview/admin/datasets', { query, signal })
}

export function createGoviewDataset(body: GoviewDatasetReq) {
  return http.post<string | number>('/goview/admin/datasets', body)
}

export function updateGoviewDataset(id: string | number, body: GoviewDatasetReq) {
  return http.put<void>(`/goview/admin/datasets/${encodeURIComponent(String(id))}`, body)
}

/** Deletes one dataset (logical delete). */
export function deleteGoviewDataset(id: string | number) {
  return http.del<void>(`/goview/admin/datasets/${encodeURIComponent(String(id))}`)
}

/**
 * Runs the stored SQL with the given parameter values through the runtime executor.
 *
 * The body is the flat name → value map matching the declared parameter names one to one; an
 * undeclared name or a missing required one fails on the server and its `msg` is what the user sees.
 *
 * The call is silent: the preview panel renders the message inline, so a toast would say it twice.
 */
export function previewGoviewDataset(id: string | number, params: Record<string, string | number | boolean | null>) {
  return http.post<GoviewDatasetPreviewResp>(
    `/goview/admin/datasets/${encodeURIComponent(String(id))}/preview`,
    params,
    { silent: true }
  )
}

export { goviewKeys } from '@/lib/query-keys'
