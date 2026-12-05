/**
 * 数据集数据源（/api/goview/runtime/dataset）的纯函数工具。
 * 这里不依赖 Vue / axios，便于单独验证 URL 解析、参数回填与列名提取。
 */

export interface DatasetParamOption {
  name: string
  type: string
  required?: boolean
  defaultValue?: unknown
}

export interface DatasetOption {
  code: string
  name: string
  maxRows?: number
  params?: DatasetParamOption[]
}

export type DatasetParamValues = Record<string, unknown>

export const DATASET_REQUEST_PREFIX = '/api/goview/runtime/dataset'

const DATASET_URL_PATTERN = /\/dataset\/([^/?#]+)\/?(?:[?#].*)?$/

/**
 * 生成图表 request.requestUrl 中持久化的数据集地址。
 */
export const buildDatasetRequestUrl = (code: string): string => {
  return `${DATASET_REQUEST_PREFIX}/${encodeURIComponent(code)}`
}

/**
 * 从 requestUrl 中提取数据集 code。
 * 仅匹配 /dataset/{code} 形式，AJAX 等其它地址返回 null。
 */
export const parseDatasetCode = (url?: string): string | null => {
  const raw = (url || '').trim()
  if (!raw) return null
  const matched = DATASET_URL_PATTERN.exec(raw)
  if (!matched) return null
  const code = matched[1]
  try {
    return decodeURIComponent(code)
  } catch (error) {
    return code
  }
}

/**
 * 按数据集中声明的参数类型恢复表单值：
 * - number -> number | null
 * - boolean -> boolean
 * - date / 其它 -> string
 * 已有值优先，缺失时才使用 defaultValue。
 */
export const normalizeDatasetParamValue = (param: DatasetParamOption, rawValue?: unknown): unknown => {
  const value = rawValue === undefined ? param.defaultValue : rawValue
  const type = (param.type || 'text').toLowerCase()

  if (type === 'number') {
    if (value === null || value === undefined || value === '') return null
    const numberValue = Number(value)
    return Number.isFinite(numberValue) ? numberValue : null
  }

  if (type === 'boolean') {
    if (typeof value === 'boolean') return value
    if (value === 'true' || value === 1 || value === '1') return true
    if (value === 'false' || value === 0 || value === '0') return false
    return false
  }

  if (type === 'date') {
    if (value === null || value === undefined || value === '') return ''
    if (typeof value === 'number') {
      const date = new Date(value)
      return Number.isNaN(date.getTime()) ? '' : date.toISOString().slice(0, 10)
    }
    return String(value).slice(0, 10)
  }

  return value === null || value === undefined ? '' : String(value)
}

/**
 * 根据数据集声明生成参数表单值；storedParams 为上一次保存的 request.Params。
 */
export const buildDatasetParamValues = (
  dataset: DatasetOption,
  storedParams?: Record<string, unknown>
): DatasetParamValues => {
  const values: DatasetParamValues = {}
  for (const param of dataset.params || []) {
    const hasStored = storedParams !== undefined && Object.prototype.hasOwnProperty.call(storedParams, param.name)
    values[param.name] = normalizeDatasetParamValue(param, hasStored ? storedParams?.[param.name] : undefined)
  }
  return values
}

/**
 * request.Params 仍沿用既有 string 字典结构；查询串最终也是字符串。
 */
export const serializeDatasetParamValue = (value: unknown): string => {
  if (value === null || value === undefined) return ''
  if (typeof value === 'boolean') return value ? 'true' : 'false'
  return String(value)
}

export const serializeDatasetParamValues = (
  dataset: DatasetOption,
  values: DatasetParamValues
): Record<string, string> => {
  const params: Record<string, string> = {}
  for (const param of dataset.params || []) {
    params[param.name] = serializeDatasetParamValue(values[param.name])
  }
  return params
}

/**
 * 返回值为空的必填参数名；false / 0 属于有效值。
 */
export const getMissingRequiredDatasetParams = (
  dataset: DatasetOption,
  values: DatasetParamValues
): string[] => {
  return (dataset.params || [])
    .filter(param => {
      if (!param.required) return false
      const value = values[param.name]
      return value === null || value === undefined || value === ''
    })
    .map(param => param.name)
}

/**
 * 取所有行对象的字段并集，用于测试结果展示列名。
 */
export const collectDatasetColumns = (rows: unknown[]): string[] => {
  const columns = new Set<string>()
  for (const row of rows) {
    if (!row || typeof row !== 'object' || Array.isArray(row)) continue
    for (const key of Object.keys(row as Record<string, unknown>)) {
      columns.add(key)
    }
  }
  return Array.from(columns)
}
