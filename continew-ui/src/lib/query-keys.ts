import type { Locale } from '@/lib/i18n/locale'
import type { AppPageQuery } from '@/lib/api/app'
import type { ClientQuery } from '@/lib/api/client'
import type { DictItemQuery, DictQuery } from '@/lib/api/dict'
import type { FilePageQuery } from '@/lib/api/file'
import type {
  GoviewCategoryBizType,
  GoviewDatasetPageQuery,
  GoviewDatasourcePageQuery,
  GoviewProjectPageQuery
} from '@/lib/api/goview'
import type { JobQuery } from '@/lib/api/job'
import type {
  EtlConfigTemplatePageQuery,
  EtlDataSourcePageQuery,
  EtlJobCategoryPageQuery,
  EtlJobInstancePageQuery,
  EtlJobPageQuery,
  EtlSqlHistoryPageQuery
} from '@/lib/api/etl'
import type { JobLogQuery } from '@/lib/api/job-log'
import type { LogPageQuery } from '@/lib/api/log'
import type { MessagePageQuery, UserNoticePageQuery } from '@/lib/api/message'
import type { NoticePageQuery } from '@/lib/api/notice'
import type { OnlineUserPageQuery } from '@/lib/api/online'
import type { PackagePageQuery } from '@/lib/api/package'
import type { RolePageQuery, RoleUserPageQuery } from '@/lib/api/role'
import type { SmsConfigQuery } from '@/lib/api/sms'
import type { SmsLogPageQuery } from '@/lib/api/sms-log'
import type { StorageQuery } from '@/lib/api/storage'
import type { TenantPageQuery } from '@/lib/api/tenant'
import type { UserPageQuery } from '@/lib/api/user'
import type { WorkbenchRange } from '@/lib/api/workbench'

/** Hierarchical query-key factories: typed keys and predictable prefix invalidation. */
export const userKeys = {
  all: ['system', 'user'] as const,
  lists: () => [...userKeys.all, 'list'] as const,
  list: (query?: UserPageQuery) => [...userKeys.lists(), query] as const,
  // The notice user picker pages users itself, so it must not share the `list` entry: an infinite
  // query reads that entry as `{ pages, pageParams }` and a single page would crash it.
  pickers: () => [...userKeys.lists(), 'picker'] as const,
  picker: (query?: UserPageQuery) => [...userKeys.pickers(), query] as const,
  details: () => [...userKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...userKeys.details(), id] as const
}

export const deptKeys = {
  all: ['system', 'dept'] as const,
  trees: () => [...deptKeys.all, 'tree'] as const,
  tree: (query?: { description?: string; status?: number }) => [...deptKeys.trees(), query] as const,
  details: () => [...deptKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...deptKeys.details(), id] as const
}

export const menuKeys = {
  all: ['system', 'menu'] as const,
  trees: () => [...menuKeys.all, 'tree'] as const,
  tree: (query?: { title?: string; status?: number }) => [...menuKeys.trees(), query] as const,
  details: () => [...menuKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...menuKeys.details(), id] as const
}

export const roleKeys = {
  all: ['system', 'role'] as const,
  lists: () => [...roleKeys.all, 'list'] as const,
  list: (query?: RolePageQuery) => [...roleKeys.lists(), query] as const,
  fullList: () => [...roleKeys.lists(), 'full'] as const,
  dicts: () => [...roleKeys.all, 'dict'] as const,
  details: () => [...roleKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...roleKeys.details(), id] as const,
  permissions: () => [...roleKeys.all, 'permission-tree'] as const,
  dataPermission: (id: string | number | null) => [...roleKeys.all, 'data-permission', id] as const,
  // Prefix key for one role's member list. Invalidation must use this key rather than `users(id)`:
  // `users(id)` appends `undefined` as the query slot, and TanStack Query's `partialMatchKey`
  // rejects a key whose trailing element has a different `typeof` than the cached one.
  usersRoot: (id: string | number | null) => [...roleKeys.all, 'users', id] as const,
  users: (id: string | number | null, query?: RoleUserPageQuery) => [...roleKeys.usersRoot(id), query] as const,
  userIds: (id: string | number | null) => [...roleKeys.all, 'user-ids', id] as const
}

export const dataRuleKeys = {
  all: ['system', 'data-rule'] as const,
  resources: () => [...dataRuleKeys.all, 'resource'] as const,
  lists: () => [...dataRuleKeys.all, 'list'] as const,
  list: (resourceId?: number) => [...dataRuleKeys.lists(), resourceId ?? 'all'] as const,
  details: () => [...dataRuleKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...dataRuleKeys.details(), id] as const
}

export const appKeys = {
  all: ['open', 'app'] as const,
  lists: () => [...appKeys.all, 'list'] as const,
  list: (query?: AppPageQuery) => [...appKeys.lists(), query] as const,
  details: () => [...appKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...appKeys.details(), id] as const,
  secrets: () => [...appKeys.all, 'secret'] as const,
  secret: (id: string | number | null) => [...appKeys.secrets(), id] as const
}

export const dashboardKeys = {
  all: ['dashboard'] as const,
  notices: () => [...dashboardKeys.all, 'notice'] as const,
  overviewPv: () => [...dashboardKeys.all, 'overview', 'pv'] as const,
  overviewIp: () => [...dashboardKeys.all, 'overview', 'ip'] as const,
  accessTrend: (days: 7 | 30) => [...dashboardKeys.all, 'access-trend', days] as const,
  geo: () => [...dashboardKeys.all, 'geo'] as const,
  timeslot: () => [...dashboardKeys.all, 'timeslot'] as const,
  module: () => [...dashboardKeys.all, 'module'] as const,
  os: () => [...dashboardKeys.all, 'os'] as const,
  browser: () => [...dashboardKeys.all, 'browser'] as const
}

/**
 * Hub workbench data. Releases sit outside the range slot: the Hub does not filter them by
 * period, so switching the chart range must not refetch them.
 */
export const workbenchKeys = {
  all: ['workbench'] as const,
  commits: (range: WorkbenchRange) => [...workbenchKeys.all, 'commits', range] as const,
  stars: (range: WorkbenchRange) => [...workbenchKeys.all, 'stars', range] as const,
  releases: () => [...workbenchKeys.all, 'releases'] as const
}

export const optionKeys = {
  all: ['system', 'option'] as const,
  lists: () => [...optionKeys.all, 'list'] as const,
  list: (category?: string) => [...optionKeys.lists(), category] as const
}

export const profileKeys = {
  all: ['user', 'profile'] as const,
  social: () => [...profileKeys.all, 'social'] as const
}

export const smsKeys = {
  all: ['system', 'sms'] as const,
  lists: () => [...smsKeys.all, 'list'] as const,
  list: (query?: SmsConfigQuery) => [...smsKeys.lists(), query] as const,
  details: () => [...smsKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...smsKeys.details(), id] as const
}

export const smsLogKeys = {
  all: ['system', 'sms-log'] as const,
  lists: () => [...smsLogKeys.all, 'list'] as const,
  list: (query?: SmsLogPageQuery) => [...smsLogKeys.lists(), query] as const
}

export const storageKeys = {
  all: ['system', 'storage'] as const,
  lists: () => [...storageKeys.all, 'list'] as const,
  list: (query?: StorageQuery) => [...storageKeys.lists(), query] as const,
  details: () => [...storageKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...storageKeys.details(), id] as const
}

export const clientKeys = {
  all: ['system', 'client'] as const,
  lists: () => [...clientKeys.all, 'list'] as const,
  list: (query?: ClientQuery) => [...clientKeys.lists(), query] as const,
  details: () => [...clientKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...clientKeys.details(), id] as const
}

export const dictKeys = {
  all: ['system', 'dict'] as const,
  displays: () => [...dictKeys.all, 'display'] as const,
  code: (code: string, locale: Locale) => [...dictKeys.displays(), code, locale] as const,
  lists: () => [...dictKeys.all, 'list'] as const,
  list: (query?: DictQuery) => [...dictKeys.lists(), query] as const,
  items: () => [...dictKeys.all, 'items'] as const,
  itemLists: () => [...dictKeys.items(), 'list'] as const,
  itemList: (query?: DictItemQuery) => [...dictKeys.itemLists(), query] as const
}

export const noticeKeys = {
  all: ['system', 'notice'] as const,
  lists: () => [...noticeKeys.all, 'list'] as const,
  list: (query?: NoticePageQuery) => [...noticeKeys.lists(), query] as const,
  details: () => [...noticeKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...noticeKeys.details(), id] as const
}

export const messageKeys = {
  all: ['user', 'message'] as const,
  unread: () => [...messageKeys.all, 'unread'] as const,
  unreadMessages: () => [...messageKeys.unread(), 'message'] as const,
  unreadNotices: () => [...messageKeys.unread(), 'notice'] as const,
  lists: () => [...messageKeys.all, 'list'] as const,
  recent: () => [...messageKeys.lists(), 'recent'] as const,
  list: (query?: MessagePageQuery) => [...messageKeys.lists(), query] as const,
  detail: (id: string | number | null) => [...messageKeys.all, 'detail', id] as const,
  noticeLists: () => [...messageKeys.all, 'notice-list'] as const,
  noticeList: (query?: UserNoticePageQuery) => [...messageKeys.noticeLists(), query] as const,
  recentNotices: () => [...messageKeys.noticeLists(), 'recent'] as const,
  noticeDetail: (id: string | number | null) => [...messageKeys.all, 'notice-detail', id] as const,
  /** Outside `all`, so a push or a read never re-opens the login popup. */
  popup: () => ['user', 'notice-popup'] as const
}

export const siteOptionKeys = {
  all: ['system', 'site-option'] as const
}

export const onlineUserKeys = {
  all: ['monitor', 'online'] as const,
  lists: () => [...onlineUserKeys.all, 'list'] as const,
  list: (query?: OnlineUserPageQuery) => [...onlineUserKeys.lists(), query] as const
}

export const logKeys = {
  all: ['monitor', 'log'] as const,
  lists: () => [...logKeys.all, 'list'] as const,
  list: (query?: LogPageQuery) => [...logKeys.lists(), query] as const,
  details: () => [...logKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...logKeys.details(), id] as const
}

export const jobKeys = {
  all: ['schedule', 'job'] as const,
  lists: () => [...jobKeys.all, 'list'] as const,
  list: (query?: JobQuery) => [...jobKeys.lists(), query] as const,
  groups: () => [...jobKeys.all, 'groups'] as const
}

export const jobLogKeys = {
  all: ['schedule', 'log'] as const,
  lists: () => [...jobLogKeys.all, 'list'] as const,
  list: (query?: JobLogQuery) => [...jobLogKeys.lists(), query] as const
}

export const tenantKeys = {
  all: ['tenant', 'management'] as const,
  lists: () => [...tenantKeys.all, 'list'] as const,
  list: (query?: TenantPageQuery) => [...tenantKeys.lists(), query] as const,
  details: () => [...tenantKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...tenantKeys.details(), id] as const
}

export const packageKeys = {
  all: ['tenant', 'package'] as const,
  lists: () => [...packageKeys.all, 'list'] as const,
  list: (query?: PackagePageQuery) => [...packageKeys.lists(), query] as const,
  details: () => [...packageKeys.all, 'detail'] as const,
  detail: (id: string | number | null) => [...packageKeys.details(), id] as const,
  dicts: () => [...packageKeys.all, 'dict'] as const,
  menus: () => [...packageKeys.all, 'menu-tree'] as const
}

export const fileKeys = {
  all: ['system', 'file'] as const,
  lists: () => [...fileKeys.all, 'list'] as const,
  list: (query?: FilePageQuery) => [...fileKeys.lists(), query] as const,
  statistics: () => [...fileKeys.all, 'statistics'] as const,
  recycleRoot: () => [...fileKeys.all, 'recycle'] as const,
  recycle: (query?: FilePageQuery) => [...fileKeys.recycleRoot(), query] as const
}

export const goviewKeys = {
  all: ['report', 'goview'] as const,
  lists: () => [...goviewKeys.all, 'list'] as const,
  list: (query?: GoviewProjectPageQuery) => [...goviewKeys.lists(), query] as const,
  datasourcesRoot: () => [...goviewKeys.all, 'datasource'] as const,
  datasourceLists: () => [...goviewKeys.datasourcesRoot(), 'list'] as const,
  datasourceList: (query?: GoviewDatasourcePageQuery) => [...goviewKeys.datasourceLists(), query] as const,
  /** Options for the dataset form's datasource dropdown: a bare list, never a paged entry. */
  datasourceOptions: () => [...goviewKeys.datasourcesRoot(), 'options'] as const,
  datasetsRoot: () => [...goviewKeys.all, 'dataset'] as const,
  datasetLists: () => [...goviewKeys.datasetsRoot(), 'list'] as const,
  datasetList: (query?: GoviewDatasetPageQuery) => [...goviewKeys.datasetLists(), query] as const,
  categoriesRoot: () => [...goviewKeys.all, 'category'] as const,
  categoryTree: (bizType: GoviewCategoryBizType) => [...goviewKeys.categoriesRoot(), 'tree', bizType] as const
}

/** ETL 插件的查询键：列表、详情与按 ID 派生的子资源统一挂在一个前缀下。 */
export const etlKeys = {
  all: ['etl'] as const,
  datasourceRoot: () => [...etlKeys.all, 'datasource'] as const,
  datasourceLists: () => [...etlKeys.datasourceRoot(), 'list'] as const,
  datasourceList: (query?: EtlDataSourcePageQuery) => [...etlKeys.datasourceLists(), query] as const,
  /** 数据源下拉选项：全量一页，供各表单复用。 */
  datasourceOptions: (status?: number) => [...etlKeys.datasourceRoot(), 'options', status ?? 'all'] as const,
  datasourceDetails: () => [...etlKeys.datasourceRoot(), 'detail'] as const,
  datasourceDetail: (id: string | number | null) => [...etlKeys.datasourceDetails(), id] as const,
  jobRoot: () => [...etlKeys.all, 'job'] as const,
  jobLists: () => [...etlKeys.jobRoot(), 'list'] as const,
  jobList: (query?: EtlJobPageQuery) => [...etlKeys.jobLists(), query] as const,
  jobDetails: () => [...etlKeys.jobRoot(), 'detail'] as const,
  jobDetail: (id: string | number | null) => [...etlKeys.jobDetails(), id] as const,
  jobVersionsRoot: (id: string | number | null) => [...etlKeys.jobRoot(), 'versions', id] as const,
  jobVersions: (id: string | number | null) => [...etlKeys.jobVersionsRoot(id), 'list'] as const,
  jobVersionDetail: (id: string | number | null, versionId: string | number | null) =>
    [...etlKeys.jobVersionsRoot(id), 'detail', versionId] as const,
  instanceRoot: () => [...etlKeys.all, 'instance'] as const,
  instanceLists: () => [...etlKeys.instanceRoot(), 'list'] as const,
  instanceList: (query?: EtlJobInstancePageQuery) => [...etlKeys.instanceLists(), query] as const,
  instanceDetails: () => [...etlKeys.instanceRoot(), 'detail'] as const,
  instanceDetail: (id: string | number | null) => [...etlKeys.instanceDetails(), id] as const,
  instanceLogs: (id: string | number | null, realtime: boolean) =>
    [...etlKeys.instanceRoot(), 'logs', id, realtime ? 'realtime' : 'tail'] as const,
  categoryRoot: () => [...etlKeys.all, 'category'] as const,
  categoryLists: () => [...etlKeys.categoryRoot(), 'list'] as const,
  categoryList: (query?: EtlJobCategoryPageQuery) => [...etlKeys.categoryLists(), query] as const,
  categoryOptions: () => [...etlKeys.categoryRoot(), 'options'] as const,
  categoryDetails: () => [...etlKeys.categoryRoot(), 'detail'] as const,
  categoryDetail: (id: string | number | null) => [...etlKeys.categoryDetails(), id] as const,
  templateRoot: () => [...etlKeys.all, 'template'] as const,
  templateLists: () => [...etlKeys.templateRoot(), 'list'] as const,
  templateList: (query?: EtlConfigTemplatePageQuery) => [...etlKeys.templateLists(), query] as const,
  templateOptions: () => [...etlKeys.templateRoot(), 'options'] as const,
  templateDetails: () => [...etlKeys.templateRoot(), 'detail'] as const,
  templateDetail: (id: string | number | null) => [...etlKeys.templateDetails(), id] as const,
  connectorRoot: () => [...etlKeys.all, 'connector'] as const,
  connectorList: () => [...etlKeys.connectorRoot(), 'list'] as const,
  connectorRules: (pluginType: string, pluginName: string) =>
    [...etlKeys.connectorRoot(), 'rules', pluginType, pluginName] as const,
  connectorTypes: () => [...etlKeys.connectorRoot(), 'types'] as const,
  statisticsRoot: () => [...etlKeys.all, 'statistics'] as const,
  statisticsOverview: () => [...etlKeys.statisticsRoot(), 'overview'] as const,
  statisticsTrend: () => [...etlKeys.statisticsRoot(), 'trend'] as const,
  engineOverview: () => [...etlKeys.statisticsRoot(), 'engine'] as const,
  sqlHistoryRoot: () => [...etlKeys.all, 'sql-history'] as const,
  sqlHistoryLists: () => [...etlKeys.sqlHistoryRoot(), 'list'] as const,
  sqlHistoryList: (query?: EtlSqlHistoryPageQuery) => [...etlKeys.sqlHistoryLists(), query] as const,
  sqlHistoryDetails: () => [...etlKeys.sqlHistoryRoot(), 'detail'] as const,
  sqlHistoryDetail: (id: string | number | null) => [...etlKeys.sqlHistoryDetails(), id] as const,
  metadataRoot: () => [...etlKeys.all, 'metadata'] as const,
  metadataTables: (datasourceId: string | number | null) =>
    [...etlKeys.metadataRoot(), 'tables', datasourceId] as const,
  metadataColumns: (datasourceId: string | number | null, tableName: string) =>
    [...etlKeys.metadataRoot(), 'columns', datasourceId, tableName] as const,
  metadataDdl: (datasourceId: string | number | null, tableName: string, targetDbType?: string) =>
    [...etlKeys.metadataRoot(), 'ddl', datasourceId, tableName, targetDbType ?? 'source'] as const
}
