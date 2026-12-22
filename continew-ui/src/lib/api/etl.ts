import { http } from '@/lib/http'
import type { PageResp } from '@/lib/api/types'

/**
 * ETL 插件契约（`/etl/**`），逐条对齐源后端 `continew-plugin-etl` 的 controller。
 *
 * 雪花 ID 在任务侧以字符串传递：`EtlJobResp.id` 超过 JS 安全整数范围时会丢精度，
 * 详情、发布、版本、DAG 预览都按字符串拼进 URL。
 */

/** ETL 数据库/连接器类型（前 7 项为 JDBC 数据库，后 5 项为非 JDBC 连接器）。 */
export type EtlDbType =
  | 'oracle'
  | 'dameng'
  | 'mysql'
  | 'postgresql'
  | 'sqlserver'
  | 'kingbase'
  | 'opengauss'
  | 'kafka'
  | 'elasticsearch'
  | 'file'
  | 'http'
  | 'rabbitmq'

/** JDBC 数据库类型，与后端 `EtlDbTypeEnum.isJdbc()` 保持一致。 */
export const ETL_JDBC_DB_TYPES = [
  'oracle',
  'dameng',
  'mysql',
  'postgresql',
  'sqlserver',
  'kingbase',
  'opengauss'
] as const satisfies readonly EtlDbType[]

export const ETL_DB_TYPE_LABELS: Readonly<Record<EtlDbType, string>> = {
  oracle: 'Oracle',
  dameng: '达梦',
  mysql: 'MySQL',
  postgresql: 'PostgreSQL',
  sqlserver: 'SQLServer',
  kingbase: '人大金仓',
  opengauss: '华为高斯',
  kafka: 'Kafka',
  elasticsearch: 'Elasticsearch',
  file: '文件',
  http: 'HTTP',
  rabbitmq: 'RabbitMQ'
}

export const ETL_DB_TYPE_OPTIONS = (Object.keys(ETL_DB_TYPE_LABELS) as EtlDbType[]).map(value => ({
  value,
  label: ETL_DB_TYPE_LABELS[value]
}))

/** 非 JDBC 扩展配置字段定义（连接信息存放于 ext_config_json）。 */
export interface NonJdbcExtField {
  key: string
  label: string
  required: boolean
  placeholder?: string
  /** `password` 或 `true` 表示密文输入，编辑回填时按密码处理。 */
  type?: string
  sensitive?: boolean
}

/** 连接器类型与数据源适配关系（`GET /etl/connector/types`）。 */
export interface EtlConnectorTypesResp {
  dbTypes: string[]
  jdbcDbTypes: string[]
  sourcePlugins: string[]
  sinkPlugins: string[]
  transformPlugins: string[]
  /** 连接器类型 → 允许绑定的数据源 dbType 列表（空数组表示无需绑定数据源）。 */
  connectorDatasourceTypes: Record<string, string[]>
  /** 非 JDBC dbType → 扩展配置字段定义。 */
  nonJdbcExtFields: Record<string, NonJdbcExtField[]>
}

export type EtlJobMode = 'BATCH' | 'STREAMING'
export type EtlSyncMode = 'FULL' | 'INCREMENTAL' | 'CUSTOM_SQL'
export type EtlWriteMode = 'INSERT' | 'UPSERT' | 'TRUNCATE_INSERT'
export type EtlIncrementalMode = 'TIMESTAMP' | 'AUTO_INCREMENT'
export type EtlJobStatus = 'DRAFT' | 'PUBLISHED' | 'DISABLED'
export type EtlScheduleStatus = 'UNBOUND' | 'ENABLED' | 'DISABLED'

export type EtlInstanceStatus =
  | 'PENDING_SUBMIT'
  | 'SUBMITTING'
  | 'RUNNING'
  | 'SUCCESS'
  | 'FAILED'
  | 'STOPPING'
  | 'STOPPED'
  | 'CANCELED'

export type EtlTriggerType = 'MANUAL' | 'SCHEDULED' | 'RERUN'

/** 启用/禁用状态（1：启用；2：禁用）。 */
export type DisEnableStatus = 1 | 2

export const ETL_SYNC_MODE_LABELS: Readonly<Record<string, string>> = {
  FULL: '全量',
  INCREMENTAL: '增量',
  CUSTOM_SQL: '自定义SQL'
}

export const ETL_WRITE_MODE_LABELS: Readonly<Record<EtlWriteMode, string>> = {
  INSERT: '追加',
  UPSERT: '更新或插入',
  TRUNCATE_INSERT: '清空后插入'
}

export const ETL_JOB_STATUS_LABELS: Readonly<Record<EtlJobStatus, string>> = {
  DRAFT: '草稿',
  PUBLISHED: '已发布',
  DISABLED: '已停用'
}

export const ETL_SCHEDULE_STATUS_LABELS: Readonly<Record<EtlScheduleStatus, string>> = {
  UNBOUND: '未绑定',
  ENABLED: '已启用',
  DISABLED: '已停用'
}

export const ETL_INSTANCE_STATUS_LABELS: Readonly<Record<EtlInstanceStatus, string>> = {
  PENDING_SUBMIT: '待提交',
  SUBMITTING: '提交中',
  RUNNING: '运行中',
  SUCCESS: '成功',
  FAILED: '失败',
  STOPPING: '停止中',
  STOPPED: '已停止',
  CANCELED: '已取消'
}

export const ETL_TRIGGER_TYPE_LABELS: Readonly<Record<EtlTriggerType, string>> = {
  MANUAL: '手工执行',
  SCHEDULED: '定时执行',
  RERUN: '重跑'
}

/** 仍在运行（含排队、停止中）的实例状态；实时日志只对这批状态轮询。 */
export const ETL_RUNNING_INSTANCE_STATUSES: ReadonlySet<string> = new Set([
  'PENDING_SUBMIT',
  'SUBMITTING',
  'RUNNING',
  'STOPPING'
])

/** 允许删除历史的终态实例。 */
export const ETL_TERMINAL_INSTANCE_STATUSES: ReadonlySet<string> = new Set(['SUCCESS', 'FAILED', 'STOPPED', 'CANCELED'])

/** 权限码，与 `Etl*Controller` 上的 `@SaCheckPermission` 一致。 */
export const ETL_PERMISSIONS = {
  datasourceList: 'etl:datasource:list',
  datasourceCreate: 'etl:datasource:create',
  datasourceUpdate: 'etl:datasource:update',
  datasourceDelete: 'etl:datasource:delete',
  datasourceTest: 'etl:datasource:test',
  /** SQL 查询页签（原 SQL 工作台的「查询数据」按钮，已挂到元数据菜单）。 */
  datasourceQuery: 'etl:datasource:query',
  /** DML/DDL 执行（原 SQL 工作台的「执行 SQL」按钮，已挂到元数据菜单）。 */
  datasourceExecute: 'etl:datasource:execute',
  jobList: 'etl:job:list',
  jobCreate: 'etl:job:create',
  jobUpdate: 'etl:job:update',
  jobDelete: 'etl:job:delete',
  jobPublish: 'etl:job:publish',
  jobTrigger: 'etl:job:trigger',
  jobSchedule: 'etl:job:schedule',
  jobCopy: 'etl:job:copy',
  instanceList: 'etl:instance:list',
  instanceStop: 'etl:instance:stop',
  instanceRerun: 'etl:instance:rerun',
  instanceDelete: 'etl:instance:delete',
  instanceClean: 'etl:instance:clean',
  categoryList: 'etl:job-category:list',
  categoryCreate: 'etl:job-category:create',
  categoryUpdate: 'etl:job-category:update',
  categoryDelete: 'etl:job-category:delete',
  templateList: 'etl:config-template:list',
  templateCreate: 'etl:config-template:create',
  templateUpdate: 'etl:config-template:update',
  templateDelete: 'etl:config-template:delete',
  connectorList: 'etl:connector:list',
  sqlHistoryList: 'etl:sql-history:list',
  sqlHistoryGet: 'etl:sql-history:get',
  sqlHistoryDelete: 'etl:sql-history:delete',
  metadataList: 'etl:metadata:list',
  metadataDdl: 'etl:metadata:ddl',
  metadataExecute: 'etl:metadata:execute',
  metadataTruncate: 'etl:metadata:truncate',
  metadataDrop: 'etl:metadata:drop'
} as const

// ==================== 数据源 ====================

export interface EtlDataSourceResp {
  /** 雪花 ID 超出 JS 安全整数范围，后端以字符串下发，前端全程按字符串处理。 */
  id: string
  name: string
  code: string
  dbType: EtlDbType
  host?: string
  port?: number
  databaseName?: string
  schemaName?: string
  jdbcUrl?: string
  username?: string
  driverClassName?: string
  extConfigJson?: string
  status: DisEnableStatus
  remark?: string
  createUser?: number
  createTime?: string
  updateUser?: number
  updateTime?: string
}

export type EtlDataSourcePageQuery = {
  page?: number
  size?: number
  name?: string
  code?: string
  dbType?: EtlDbType
  status?: DisEnableStatus
}

export interface EtlDataSourceReq {
  id?: string
  name: string
  code: string
  dbType: EtlDbType
  host?: string
  port?: number
  databaseName?: string
  schemaName?: string
  jdbcUrl?: string
  username?: string
  /** `encryptByRsa(明文)`；编辑时留空表示不修改。 */
  password?: string
  driverClassName?: string
  extConfigJson?: string
  status?: DisEnableStatus
  remark?: string
}

/** `POST /etl/datasource/{id}/test` 的返回；失败连接也是成功信封，须由调用方读 `success`。 */
export interface EtlConnectionTestResult {
  success: boolean
  message?: string
}

export function listEtlDatasources(query: EtlDataSourcePageQuery, signal?: AbortSignal) {
  return http.get<PageResp<EtlDataSourceResp>>('/etl/datasource', { query, signal })
}

export function getEtlDatasource(id: number | string) {
  return http.get<EtlDataSourceResp>(`/etl/datasource/${id}`)
}

export function createEtlDatasource(body: EtlDataSourceReq) {
  return http.post<void>('/etl/datasource', body)
}

export function updateEtlDatasource(id: number | string, body: EtlDataSourceReq) {
  return http.put<void>(`/etl/datasource/${id}`, body)
}

export function deleteEtlDatasource(id: number | string) {
  return http.del<void>(`/etl/datasource/${id}`)
}

export function testEtlDatasource(id: number | string) {
  return http.post<EtlConnectionTestResult>(`/etl/datasource/${id}/test`)
}

export function updateEtlDatasourceStatus(id: number | string, status: DisEnableStatus) {
  return http.patch<void>(`/etl/datasource/${id}/status`, { status })
}

/** 复制数据源：后端生成同配置副本并给编码追加后缀。 */
export function copyEtlDatasource(id: number | string) {
  return http.post<string>(`/etl/datasource/${id}/copy`)
}

export function batchDeleteEtlDatasources(ids: readonly (number | string)[]) {
  return http.post<void>('/etl/datasource/batch/delete', ids)
}

export function listDatasourceTables(id: number | string, signal?: AbortSignal) {
  return http.get<string[]>(`/etl/datasource/${id}/tables`, { signal })
}

export function listTableColumns(id: number | string, tableName: string, signal?: AbortSignal) {
  return http.get<TableColumn[]>(`/etl/datasource/${id}/tables/${encodeURIComponent(tableName)}/columns`, { signal })
}

export function listTablePrimaryKeys(id: number | string, tableName: string) {
  return http.get<string[]>(`/etl/datasource/${id}/tables/${encodeURIComponent(tableName)}/primary-keys`)
}

// ==================== 表字段 ====================

export interface TableColumn {
  columnName: string
  dataType: number
  typeName: string
  columnSize: number
  nullable: boolean
  remarks?: string
}

// ==================== 字段映射 ====================

export type FieldMappingType = 'AUTO' | 'MANUAL' | 'DEFAULT' | 'CONSTANT' | 'EXPRESSION' | 'REPLACE'

export interface FieldMappingItem {
  /** 源字段名（AUTO/MANUAL 时使用，EXPRESSION 时为逗号分隔的多字段）。 */
  sourceField?: string | null
  targetField: string
  type: FieldMappingType
  /** DEFAULT/CONSTANT 时的取值。 */
  defaultValue?: string | null
  /** EXPRESSION 时的表达式。 */
  expression?: string | null
  /** REPLACE 时的原值 → 新值。 */
  replaceRule?: Record<string, string> | null
  /** 该目标字段是否为主键。 */
  primaryKey?: boolean
}

/** 多表字段映射：源表名 → 该表的映射行。 */
export type MultiTableFieldMapping = Record<string, FieldMappingItem[]>

/** 多表映射行，UPSERT 下每表可独立主键。 */
export interface MultiTableMappingRow {
  sourceTable: string
  sinkTable: string
  primaryKeys?: string
}

export type TransformPluginType = 'Filter' | 'Sql'

export interface TransformFilterConfig {
  /** 字段名 → 条件表达式。 */
  fields: Record<string, string>
}

export interface TransformSqlConfig {
  query: string
}

export type TransformRuleItem =
  | { pluginName: 'Filter'; config: TransformFilterConfig }
  | { pluginName: 'Sql'; config: TransformSqlConfig }

// ==================== 任务 ====================

export interface EtlJobResp {
  id: string
  jobName: string
  jobCode: string
  jobMode: EtlJobMode
  syncMode?: EtlSyncMode
  sourceTable?: string
  sourceSql?: string
  sinkTable?: string
  incrementalColumn?: string
  incrementalMode?: string
  incrementalStartValue?: string
  lastIncrementalValue?: string
  incrementalWindowSeconds?: number
  sourceType: string
  sinkType: string
  sourceDatasourceId?: string
  sinkDatasourceId?: string
  transformConfigJson?: string
  jobConfigJson: string
  dagJson?: string
  editorMode?: string
  fieldMappingJson?: string
  multiTableMappingJson?: string
  sourceConnectorConfigJson?: string
  sinkConnectorConfigJson?: string
  publishedConfigJson?: string
  incrementalConfigJson?: string
  sinkPrimaryKeys?: string
  writeMode?: EtlWriteMode
  retryCount?: number
  retryIntervalSeconds?: number
  versionNo?: number
  status: EtlJobStatus
  scheduleStatus: EtlScheduleStatus
  scheduleJobId?: number
  lastEngineJobId?: string
  categoryId?: string
  categoryName?: string
  scheduleCron?: string
  remark?: string
  createUser?: number
  createTime?: string
  updateUser?: number
  updateTime?: string
}

export type EtlJobPageQuery = {
  page?: number
  size?: number
  jobName?: string
  jobCode?: string
  jobMode?: EtlJobMode
  status?: EtlJobStatus
  scheduleStatus?: EtlScheduleStatus
  categoryId?: string
}

export interface EtlJobReq {
  id?: string
  jobName: string
  jobCode: string
  jobMode: EtlJobMode
  syncMode?: EtlSyncMode
  sourceType: string
  sinkType: string
  sourceDatasourceId?: string
  sinkDatasourceId?: string
  sourceTable?: string
  sourceSql?: string
  sinkTable?: string
  incrementalColumn?: string
  incrementalMode?: EtlIncrementalMode
  incrementalStartValue?: string
  lastIncrementalValue?: string
  incrementalWindowSeconds?: number
  transformConfigJson?: string
  jobConfigJson: string
  dagJson?: string
  editorMode?: string
  fieldMappingJson?: string
  incrementalConfigJson?: string
  sourceConnectorConfigJson?: string
  sinkConnectorConfigJson?: string
  multiTableMappingJson?: string
  sinkPrimaryKeys?: string
  writeMode?: EtlWriteMode
  retryCount?: number
  retryIntervalSeconds?: number
  categoryId?: string
  remark?: string
}

export interface EtlJobPublishReq {
  publishNote?: string
}

export interface EtlJobScheduleReq {
  cron: string
  description?: string
}

export interface EtlJobVersionItem {
  id: string
  versionNo: number
  publishNote?: string
  publishedTime?: string
}

export interface EtlJobVersionDetail {
  id: string
  jobId: string
  versionNo: number
  configSnapshotJson?: string
  renderedConfigJson?: string
  publishNote?: string
  publishedBy?: number
  publishedTime?: string
}

export function listEtlJobs(query: EtlJobPageQuery, signal?: AbortSignal) {
  return http.get<PageResp<EtlJobResp>>('/etl/job', { query, signal })
}

export function getEtlJob(id: string | number, signal?: AbortSignal) {
  return http.get<EtlJobResp>(`/etl/job/${id}`, { signal })
}

export function createEtlJob(body: EtlJobReq) {
  return http.post<{ id: string }>('/etl/job', body)
}

export function updateEtlJob(id: string | number, body: EtlJobReq) {
  return http.put<void>(`/etl/job/${id}`, body)
}

export function deleteEtlJob(id: number | string) {
  return http.del<void>(`/etl/job/${id}`)
}

export function copyEtlJob(id: number | string) {
  return http.post<number | string>(`/etl/job/${id}/copy`)
}

export function publishEtlJob(id: number | string, body: EtlJobPublishReq) {
  return http.post<EtlJobResp>(`/etl/job/publish/${id}`, body)
}

export function triggerEtlJob(id: number | string) {
  return http.post<EtlJobInstanceResp>(`/etl/job/trigger/${id}`)
}

export function enableEtlJobSchedule(id: number | string, body: EtlJobScheduleReq) {
  return http.post<EtlJobResp>(`/etl/job/schedule/enable/${id}`, body)
}

export function disableEtlJobSchedule(id: number | string) {
  return http.post<EtlJobResp>(`/etl/job/schedule/disable/${id}`)
}

export function enableEtlJob(id: number | string) {
  return http.post<EtlJobResp>(`/etl/job/enable/${id}`)
}

export function disableEtlJob(id: number | string) {
  return http.post<EtlJobResp>(`/etl/job/disable/${id}`)
}

export function batchDeleteEtlJobs(ids: readonly (number | string)[]) {
  return http.post<void>('/etl/job/batch/delete', ids)
}

export function batchEnableEtlJobs(ids: readonly (number | string)[]) {
  return http.post<void>('/etl/job/batch/enable', ids)
}

export function batchDisableEtlJobs(ids: readonly (number | string)[]) {
  return http.post<void>('/etl/job/batch/disable', ids)
}

/** 导出任务配置：返回可直接写入 JSON 文件的配置对象。 */
export function exportEtlJob(id: number | string) {
  return http.get<Record<string, unknown>>(`/etl/job/export/${id}`)
}

export function importEtlJob(config: Record<string, unknown>) {
  return http.post<number | string>('/etl/job/import', config)
}

export function listEtlJobVersions(id: number | string) {
  return http.get<EtlJobVersionItem[]>(`/etl/job/versions/${id}`)
}

export function getEtlJobVersionDetail(jobId: number | string, versionId: number | string) {
  return http.get<EtlJobVersionDetail>(`/etl/job/versions/${jobId}/${versionId}`)
}

export function rollbackEtlJobVersion(jobId: number | string, versionId: number | string) {
  return http.post<EtlJobResp>(`/etl/job/versions/rollback/${jobId}/${versionId}`)
}

/** 引擎健康检查（`GET /etl/job/health`）。 */
export interface EngineHealthCheck {
  engineUrl: string
  reachable: boolean
  message: string
  timestamp: string
}

export function checkEtlEngineHealth() {
  return http.get<EngineHealthCheck>('/etl/job/health')
}

/** 渲染后的 SeaTunnel 配置预览。 */
export interface PreviewRenderedConfig {
  renderedConfig: string
  placeholders: string[]
  /** 非空表示连接信息缺失，发布时会被拦截。 */
  unresolvedPlaceholders?: string[]
}

export function previewEtlJobConfig(id: number | string, signal?: AbortSignal) {
  return http.get<PreviewRenderedConfig>(`/etl/job/preview/${id}`, { signal })
}

/** 基于当前表单数据渲染配置，不落库。 */
export function previewEtlJobConfigByForm(body: EtlJobReq) {
  return http.post<PreviewRenderedConfig>('/etl/job/preview-form', body)
}

// ==================== 实例 ====================

export interface EtlJobInstanceResp {
  id: string
  jobId: string
  jobVersionId?: string
  engineJobId?: string
  jobName?: string
  jobCode?: string
  triggerType: EtlTriggerType
  status: EtlInstanceStatus
  engineStatus?: string
  startTime?: string
  endTime?: string
  durationMs?: number
  sourceCount?: number
  sinkCount?: number
  metricsJson?: string
  errorMessage?: string
  rawResponseJson?: string
  retryCount?: number
  runtimeRetryCount?: number
  nextRetryTime?: string
  createUser?: number
  createTime?: string
  updateUser?: number
  updateTime?: string
}

export type EtlJobInstancePageQuery = {
  page?: number
  size?: number
  jobId?: string
  status?: EtlInstanceStatus
  triggerType?: EtlTriggerType
  /** `YYYY-MM-DD HH:mm:ss` */
  startTimeStart?: string
  /** `YYYY-MM-DD HH:mm:ss` */
  startTimeEnd?: string
}

export function listEtlInstances(query: EtlJobInstancePageQuery, signal?: AbortSignal) {
  return http.get<PageResp<EtlJobInstanceResp>>('/etl/job-instance', { query, signal })
}

export function getEtlInstance(id: number | string) {
  return http.get<EtlJobInstanceResp>(`/etl/job-instance/${id}`)
}

export function stopEtlInstance(id: number | string) {
  return http.post<EtlJobInstanceResp>(`/etl/job-instance/stop/${id}`)
}

export function rerunEtlInstance(id: number | string) {
  return http.post<EtlJobInstanceResp>(`/etl/job-instance/rerun/${id}`)
}

export function batchDeleteEtlInstances(ids: readonly (number | string)[]) {
  return http.post<void>('/etl/job-instance/batch/delete', ids)
}

/** 按保留天数清理终态实例；不传天数时用后端默认值。返回删除条数。 */
export function cleanupEtlInstances(retentionDays?: number) {
  return http.post<number>('/etl/job-instance/cleanup', undefined, {
    query: retentionDays === undefined ? undefined : { retentionDays }
  })
}

export interface InstanceLog {
  errorMessage?: string
  metricsJson?: string
  rawResponseJson?: string
  engineStatus?: string
  engineJobId?: string
  retryCount?: number
}

export function getInstanceLogs(id: number | string) {
  return http.get<InstanceLog>(`/etl/job-instance/${id}/logs`)
}

export function getRealtimeInstanceLogs(id: number | string) {
  return http.get<InstanceLog>(`/etl/job-instance/${id}/logs/realtime`)
}

export function getInstanceLogHistory(id: number | string, query?: { startTime?: string; endTime?: string }) {
  return http.get<InstanceLog>(`/etl/job-instance/${id}/logs/history`, { query })
}

// ==================== 连接器 ====================

/** SeaTunnel optionRules 元素。 */
export interface ConnectorOptionRule {
  field: string
  type?: string
  required?: boolean
  defaultValue?: unknown
  description?: string
  options?: { label: string; value: unknown }[]
  validation?: string
  order?: number
}

export interface EtlConnectorInfoResp {
  pluginType: string
  pluginName: string
  ruleCount?: number | null
  versionTag?: string
  cached?: boolean
  expireTime?: string
}

export interface ConnectorRulesResp {
  optionRules?: ConnectorOptionRule[]
  versionTag?: string
}

export function queryConnectorRules(pluginType: string, pluginName: string) {
  return http.get<ConnectorRulesResp>('/etl/connector/rules', { query: { pluginType, pluginName } })
}

export function listEtlConnectors(pluginType?: string) {
  return http.get<EtlConnectorInfoResp[]>('/etl/connector/list', {
    query: pluginType ? { pluginType } : undefined
  })
}

export function refreshEtlConnectorCache(pluginType: string, pluginName: string) {
  return http.post<void>('/etl/connector/refresh', undefined, { query: { pluginType, pluginName } })
}

export function refreshAllEtlConnectorCache() {
  return http.post<number>('/etl/connector/refresh-all')
}

export function queryConnectorTypes() {
  return http.get<EtlConnectorTypesResp>('/etl/connector/types')
}

export function listConnectorTemplates() {
  return http.get<EtlConfigTemplateResp[]>('/etl/connector/templates')
}

export function generateBaseConfig(params: {
  sourceType: string
  sinkType: string
  syncMode?: string
  writeMode?: string
}) {
  return http.get<{ configJson: string }>('/etl/connector/generate-base-config', { query: params })
}

// ==================== DAG ====================

export interface DagPreviewResult {
  renderedConfig: string
  errors: string[]
  warnings: string[]
}

export interface DagValidateResult {
  valid: boolean
  errors: string[]
  warnings: string[]
}

/** DAG 可用插件。 */
export interface PluginInfo {
  name: string
  label: string
  kind: 'SOURCE' | 'TRANSFORM' | 'SINK'
  needsDatasource: boolean
}

export function previewDagConfig(body: { jobId: number | string; dagJson: string }) {
  return http.post<DagPreviewResult>('/etl/dag/preview', body)
}

export function validateDagConfig(dagJson: string) {
  return http.post<DagValidateResult>('/etl/dag/validate', { dagJson })
}

export function listDagPlugins(kind?: string) {
  return http.get<Record<string, PluginInfo[]>>('/etl/dag/plugins', { query: kind ? { kind } : undefined })
}

// ==================== 统计 ====================

export interface StatisticsOverview {
  total: number
  todayCount: number
  successCount: number
  failedCount: number
  runningCount: number
  successRate: number
}

export interface StatisticsTrendItem {
  date: string
  total: number
  success: number
  failed: number
  sourceCount: number
  sinkCount: number
}

export interface EngineOverview {
  engineUrl: string
  reachable: boolean
  message: string
  timestamp: string
  runningCount?: number
  finishedCount?: number
  failedCount?: number
}

export function getStatisticsOverview(signal?: AbortSignal) {
  return http.get<StatisticsOverview>('/etl/statistics/overview', { signal })
}

export function getJobStatistics(jobId: number | string) {
  return http.get<Record<string, unknown>>(`/etl/statistics/job/${jobId}`)
}

export function getStatisticsTrend(signal?: AbortSignal) {
  return http.get<StatisticsTrendItem[]>('/etl/statistics/trend', { signal })
}

export function getEngineOverview(signal?: AbortSignal) {
  return http.get<EngineOverview>('/etl/statistics/engine', { signal })
}

// ==================== 任务分类 ====================

export interface EtlJobCategoryResp {
  id: string
  name: string
  code: string
  sort: number
  status: DisEnableStatus
  remark?: string
  createTime?: string
  updateTime?: string
}

export type EtlJobCategoryPageQuery = {
  page?: number
  size?: number
  name?: string
  status?: DisEnableStatus
}

export interface EtlJobCategoryReq {
  id?: string
  name: string
  code: string
  sort?: number
  status?: DisEnableStatus
  remark?: string
}

export function listEtlJobCategories(query: EtlJobCategoryPageQuery, signal?: AbortSignal) {
  return http.get<PageResp<EtlJobCategoryResp>>('/etl/job-category', { query, signal })
}

export function getEtlJobCategory(id: number | string) {
  return http.get<EtlJobCategoryResp>(`/etl/job-category/${id}`)
}

export function createEtlJobCategory(body: EtlJobCategoryReq) {
  return http.post<void>('/etl/job-category', body)
}

export function updateEtlJobCategory(id: number | string, body: EtlJobCategoryReq) {
  return http.put<void>(`/etl/job-category/${id}`, body)
}

export function deleteEtlJobCategory(id: number | string) {
  return http.del<void>(`/etl/job-category/${id}`)
}

// ==================== 配置模板 ====================

export interface EtlConfigTemplateResp {
  id: string
  name: string
  code: string
  sourceType?: string
  sinkType?: string
  syncMode?: string
  description?: string
  configJson: string
  placeholders?: string
  sort: number
  status: DisEnableStatus
  createTime?: string
  updateTime?: string
}

export type EtlConfigTemplatePageQuery = {
  page?: number
  size?: number
  name?: string
  sourceType?: string
  sinkType?: string
  syncMode?: string
  status?: DisEnableStatus
}

export interface EtlConfigTemplateReq {
  id?: string
  name: string
  code: string
  sourceType?: string
  sinkType?: string
  syncMode?: string
  description?: string
  configJson: string
  placeholders?: string
  sort?: number
  status?: DisEnableStatus
}

export function listEtlConfigTemplates(query: EtlConfigTemplatePageQuery, signal?: AbortSignal) {
  return http.get<PageResp<EtlConfigTemplateResp>>('/etl/config-template', { query, signal })
}

export function getEtlConfigTemplate(id: number | string) {
  return http.get<EtlConfigTemplateResp>(`/etl/config-template/${id}`)
}

export function createEtlConfigTemplate(body: EtlConfigTemplateReq) {
  return http.post<void>('/etl/config-template', body)
}

export function updateEtlConfigTemplate(id: number | string, body: EtlConfigTemplateReq) {
  return http.put<void>(`/etl/config-template/${id}`, body)
}

export function deleteEtlConfigTemplate(id: number | string) {
  return http.del<void>(`/etl/config-template/${id}`)
}

// ==================== SQL 执行 ====================

export interface SqlQueryResult {
  columns: string[]
  rows: Record<string, unknown>[]
  affectedRows: number
}

/** DML/DDL 执行结果。 */
export interface SqlExecuteResult {
  affectedRows: number
  messages: string[]
}

/** 执行查询 SQL（SELECT）。 */
export function executeSqlQuery(id: number | string, sql: string) {
  return http.post<SqlQueryResult>(`/etl/datasource/${id}/query`, { sql })
}

/** 解析 SQL 列名，不拉数据行（字段映射用）。 */
export function listSqlColumns(id: number | string, sql: string) {
  return http.post<string[]>(`/etl/datasource/${id}/sql-columns`, { sql })
}

/** 执行 DML/DDL。 */
export function executeSql(id: number | string, sql: string) {
  return http.post<SqlExecuteResult>(`/etl/datasource/${id}/execute-sql`, { sql })
}

// ==================== SQL 执行历史 ====================

export interface EtlSqlHistoryResp {
  id: string
  datasourceId: string
  datasourceName: string
  sqlContent: string
  sqlType: string
  status: number
  affectedRows: number
  errorMessage?: string
  costMs: number
  createUser?: number
  createUserString?: string
  createTime?: string
}

export type EtlSqlHistoryPageQuery = {
  page?: number
  size?: number
  datasourceId?: string
  sqlType?: string
  status?: number
  /**
   * 创建时间范围，两个 `YYYY-MM-DD HH:mm:ss` 以逗号连接。
   *
   * 后端字段是 `List<LocalDateTime>`，`QueryType.BETWEEN` 按单个请求参数逗号切分绑定。
   */
  createTime?: string
}

export function listEtlSqlHistory(query: EtlSqlHistoryPageQuery, signal?: AbortSignal) {
  return http.get<PageResp<EtlSqlHistoryResp>>('/etl/sql-history', { query, signal })
}

export function getEtlSqlHistory(id: number | string) {
  return http.get<EtlSqlHistoryResp>(`/etl/sql-history/${id}`)
}

export function deleteEtlSqlHistory(id: number | string) {
  return http.del<void>(`/etl/sql-history/${id}`)
}

// ==================== 元数据 ====================

export function listMetadataTables(id: number | string, signal?: AbortSignal) {
  return http.get<string[]>(`/etl/metadata/${id}/tables`, { signal })
}

export function listMetadataColumns(id: number | string, tableName: string, signal?: AbortSignal) {
  return http.get<TableColumn[]>(`/etl/metadata/${id}/tables/${encodeURIComponent(tableName)}/columns`, { signal })
}

/** 生成 DDL；`targetDbType` 用于跨库类型映射。 */
export function generateTableDdl(id: number | string, tableName: string, targetDbType?: string) {
  return http.get<string>(`/etl/metadata/${id}/tables/${encodeURIComponent(tableName)}/ddl`, {
    query: targetDbType ? { targetDbType } : undefined
  })
}

export function executeTableDdl(id: number | string, tableName: string, targetDatasourceId: number | string) {
  return http.post<SqlExecuteResult>(`/etl/metadata/${id}/tables/${encodeURIComponent(tableName)}/execute`, undefined, {
    query: { targetDsId: targetDatasourceId }
  })
}

export function truncateMetadataTable(id: number | string, tableName: string) {
  return http.post<SqlExecuteResult>(`/etl/metadata/${id}/tables/${encodeURIComponent(tableName)}/truncate`)
}

export function dropMetadataTable(id: number | string, tableName: string) {
  return http.del<SqlExecuteResult>(`/etl/metadata/${id}/tables/${encodeURIComponent(tableName)}`)
}

export { etlKeys } from '@/lib/query-keys'
