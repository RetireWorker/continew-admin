import type { ConnectorOptionRule, EtlDbType } from '@/lib/api/etl'
import { ETL_JDBC_DB_TYPES } from '@/lib/api/etl'

/** 连接器类型 → 允许绑定的数据源 dbType，与后端 `EtlConnectorUtils` 保持一致。 */
export const CONNECTOR_DATASOURCE_TYPES: Readonly<Record<string, readonly string[]>> = {
  Jdbc: ETL_JDBC_DB_TYPES,
  'MySQL-CDC': ETL_JDBC_DB_TYPES,
  'Oracle-CDC': ETL_JDBC_DB_TYPES,
  'Postgres-CDC': ETL_JDBC_DB_TYPES,
  'SQLServer-CDC': ETL_JDBC_DB_TYPES,
  'MongoDB-CDC': ETL_JDBC_DB_TYPES,
  Kafka: ['kafka'],
  RabbitMQ: ['rabbitmq'],
  Elasticsearch: ['elasticsearch'],
  File: ['file'],
  Http: ['http'],
  Console: []
}

/** 无需绑定数据源的连接器（Console 仅调试输出）。 */
const NO_DATASOURCE_CONNECTORS: ReadonlySet<string> = new Set(['Console'])

/** 由数据源自动填充的连接字段，参数面板里不展示，避免重复填写。 */
export const DATASOURCE_CONNECTION_FIELDS: ReadonlySet<string> = new Set([
  'url',
  'base-url',
  'server-url',
  'driver',
  'username',
  'password',
  'host',
  'hostname',
  'port',
  'database',
  'database-name',
  'database-names',
  'schema-name',
  'schema'
])

/** 连接器是否属于 JDBC 家族（Jdbc 与各类 -CDC）。 */
export function isJdbcConnector(connectorType?: string): boolean {
  if (!connectorType) return false
  return connectorType === 'Jdbc' || connectorType.endsWith('-CDC')
}

export function needsDatasource(connectorType?: string): boolean {
  if (!connectorType) return true
  return !NO_DATASOURCE_CONNECTORS.has(connectorType)
}

/** 连接器可用的数据源 dbType；空数组表示不限制。 */
export function allowedDatasourceDbTypes(connectorType?: string): readonly string[] {
  if (!connectorType) return []
  return CONNECTOR_DATASOURCE_TYPES[connectorType] ?? []
}

export function isJdbcDbType(dbType?: string): boolean {
  if (!dbType) return false
  return (ETL_JDBC_DB_TYPES as readonly string[]).includes(dbType as EtlDbType)
}

/**
 * 过滤连接器参数面板的规则：
 * - 去掉数据源已提供的连接字段；
 * - JDBC 家族隐藏 input/text（连接信息来自数据源），非 JDBC 保留业务参数。
 */
export function filterConnectorRules(
  rules: readonly ConnectorOptionRule[],
  options: { jdbc: boolean }
): ConnectorOptionRule[] {
  return rules.filter(rule => {
    if (DATASOURCE_CONNECTION_FIELDS.has(rule.field.toLowerCase())) return false
    if (options.jdbc && (rule.type === 'input' || rule.type === 'text')) return false
    return true
  })
}

/** 各插件由后端从数据源注入的字段（DAG 节点配置用）。 */
export const DATASOURCE_FILLED_FIELDS: Readonly<Record<string, readonly string[]>> = {
  Jdbc: ['url', 'driver', 'username', 'password', 'query'],
  'MySQL-CDC': ['hostname', 'port', 'username', 'password'],
  'Oracle-CDC': ['hostname', 'port', 'username', 'password'],
  'Postgres-CDC': ['hostname', 'port', 'username', 'password'],
  Elasticsearch: ['hosts', 'username', 'password']
}

/** 按 `order` 稳定排序动态表单项。 */
export function sortRulesByOrder(rules: readonly ConnectorOptionRule[]): ConnectorOptionRule[] {
  return [...rules].sort((a, b) => (a.order ?? 999) - (b.order ?? 999))
}

/** 动态表单初值：有默认值取默认值，布尔取 false，其余空串。 */
export function buildRuleDefaults(rules: readonly ConnectorOptionRule[]): Record<string, unknown> {
  const values: Record<string, unknown> = {}
  for (const rule of rules) {
    if (rule.defaultValue !== undefined && rule.defaultValue !== null) {
      values[rule.field] = rule.defaultValue
    } else if (rule.type === 'boolean') {
      values[rule.field] = false
    } else {
      values[rule.field] = ''
    }
  }
  return values
}
