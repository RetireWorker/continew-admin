/** 元数据页 SQL 工具的纯函数部分，便于单测覆盖方言差异。 */

/**
 * 标识符引用：
 * - Oracle/达梦用双引号，避免标识符被强制转大写；
 * - MySQL 反引号；SQLServer 方括号；PostgreSQL 系不加引号。
 */
export function quoteIdentifier(identifier: string, dbType?: string): string {
  if (!identifier) return ''
  if (dbType === 'oracle' || dbType === 'dameng') {
    return `"${identifier.replaceAll('"', '""')}"`
  }
  if (dbType === 'mysql') {
    return `\`${identifier}\``
  }
  if (dbType === 'sqlserver') {
    return `[${identifier}]`
  }
  return identifier
}

/** 预览查询按方言限制行数：Oracle/达梦 ROWNUM、SQLServer TOP、其余 LIMIT。 */
export function buildPreviewSql(table: string, dbType: string | undefined, limit: number): string {
  if (dbType === 'oracle' || dbType === 'dameng') {
    return `SELECT * FROM ${table} WHERE ROWNUM <= ${limit};`
  }
  if (dbType === 'sqlserver') {
    return `SELECT TOP ${limit} * FROM ${table};`
  }
  return `SELECT * FROM ${table} LIMIT ${limit};`
}

/** 检测 DDL 关键字，执行前需要二次确认。 */
export function isDdlStatement(sql: string): boolean {
  return /\b(CREATE|ALTER|DROP)\b/.test(sql.trim().toUpperCase())
}

/** 美化 JSON 文本；非法 JSON 原样返回，空值返回空串。 */
export function prettyJsonText(json?: string | null): string {
  if (!json) return ''
  try {
    return JSON.stringify(JSON.parse(json), null, 2)
  } catch {
    return json
  }
}

/** 列表里的 SQL 摘要：单行化并截断。 */
export function summarizeSql(sql: string, maxLength = 100): string {
  const singleLine = sql.replaceAll(/\s+/g, ' ').trim()
  return singleLine.length > maxLength ? `${singleLine.slice(0, maxLength)}...` : singleLine
}
