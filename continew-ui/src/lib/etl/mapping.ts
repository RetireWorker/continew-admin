import type { FieldMappingItem, FieldMappingType, MultiTableFieldMapping, TableColumn } from '@/lib/api/etl'

/** DEFAULT/CONSTANT 不需要源字段。 */
export function isSourceFieldDisabled(type: FieldMappingType): boolean {
  return type === 'DEFAULT' || type === 'CONSTANT'
}

/**
 * 切换映射类型时清掉不属于该类型的配置，避免残留值随保存提交。
 *
 * REPLACE 重置为空对象，让用户从零配置替换规则。
 */
export function resetMappingByType(item: FieldMappingItem, type: FieldMappingType): FieldMappingItem {
  return {
    ...item,
    type,
    defaultValue: type === 'DEFAULT' || type === 'CONSTANT' ? (item.defaultValue ?? '') : null,
    expression: type === 'EXPRESSION' ? (item.expression ?? '') : null,
    replaceRule: type === 'REPLACE' ? (item.replaceRule ?? {}) : null,
    sourceField: isSourceFieldDisabled(type) ? null : item.sourceField
  }
}

/**
 * 按同名字段（忽略大小写）自动匹配，未匹配的目标字段以 DEFAULT 列出。
 *
 * 与源界面一致：未匹配项保留给用户补默认值或改表达式，不静默丢弃目标列。
 */
export function buildAutoMapping(
  sourceColumns: readonly TableColumn[],
  targetColumns: readonly TableColumn[]
): FieldMappingItem[] {
  const rows: FieldMappingItem[] = []

  for (const source of sourceColumns) {
    const match = targetColumns.find(target => target.columnName.toLowerCase() === source.columnName.toLowerCase())
    if (!match) continue
    rows.push({
      sourceField: source.columnName,
      targetField: match.columnName,
      type: 'AUTO',
      defaultValue: null,
      expression: null,
      replaceRule: null,
      primaryKey: false
    })
  }

  for (const target of targetColumns) {
    if (rows.some(row => row.targetField === target.columnName)) continue
    rows.push({
      sourceField: null,
      targetField: target.columnName,
      type: 'DEFAULT',
      defaultValue: '',
      expression: null,
      replaceRule: null,
      primaryKey: false
    })
  }

  return rows
}

export function createEmptyMapping(): FieldMappingItem {
  return {
    sourceField: null,
    targetField: '',
    type: 'MANUAL',
    defaultValue: null,
    expression: null,
    replaceRule: null,
    primaryKey: false
  }
}

/** 勾选为主键的目标字段，逗号连接；无则空串。 */
export function detectPrimaryKeys(items: readonly FieldMappingItem[]): string {
  return items
    .filter(item => item.primaryKey === true && item.targetField)
    .map(item => item.targetField)
    .join(',')
}

/** 保存时丢弃完全空白的行，与源界面的过滤条件一致。 */
export function compactMappings(items: readonly FieldMappingItem[]): FieldMappingItem[] {
  return items.filter(
    item => item.sourceField || item.targetField || item.defaultValue || item.expression || item.primaryKey
  )
}

/**
 * 多表模式的输出：只保留仍有映射行的表，行本身不过滤（与源界面一致）。
 */
export function buildMultiTableMappings(
  rows: readonly { sourceTable: string }[],
  cache: MultiTableFieldMapping
): MultiTableFieldMapping {
  const result: MultiTableFieldMapping = {}
  for (const row of rows) {
    const items = cache[row.sourceTable]
    if (items && items.length > 0) {
      result[row.sourceTable] = items
    }
  }
  return result
}

/**
 * 把存储的映射 JSON 还原成「扁平数组」或「按表分组对象」。
 *
 * 旧数据是扁平数组；多表新格式是对象。无法解析时返回空，页面按空映射处理。
 */
export function parseMappingJson(json?: string | null): FieldMappingItem[] | MultiTableFieldMapping {
  if (!json || !json.trim()) return []
  try {
    const parsed: unknown = JSON.parse(json)
    if (Array.isArray(parsed)) {
      return parsed.map(item => ({
        ...(item as FieldMappingItem),
        primaryKey: (item as FieldMappingItem).primaryKey ?? false
      }))
    }
    if (parsed && typeof parsed === 'object') {
      return parsed as MultiTableFieldMapping
    }
  } catch {
    return []
  }
  return []
}

/**
 * 多表模式回显：对象格式只载入当前映射里存在的表；扁平数组作为所有表的初始默认映射（深拷贝）。
 */
export function resolveMultiTableCache(
  parsed: FieldMappingItem[] | MultiTableFieldMapping,
  sourceTables: readonly string[]
): MultiTableFieldMapping {
  if (Array.isArray(parsed)) {
    const cache: MultiTableFieldMapping = {}
    for (const table of sourceTables) {
      cache[table] = parsed.map(item => ({
        ...item,
        ...(item.replaceRule ? { replaceRule: { ...item.replaceRule } } : {})
      }))
    }
    return cache
  }

  const cache: MultiTableFieldMapping = {}
  for (const table of sourceTables) {
    const items = parsed[table]
    if (Array.isArray(items)) {
      cache[table] = items
    }
  }
  return cache
}
