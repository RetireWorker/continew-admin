/**
 * 后端项目 content 的加载决策。
 *
 * 新建项目时后端不写 draftContent，历史冒烟数据也可能只有 componentList，
 * 这些内容不能按完整项目直接反序列化，否则 updateComponent 会在画布配置上取属性失败。
 */

export const isPlainRecord = (value: unknown): value is Record<string, unknown> => {
  return !!value && typeof value === 'object' && !Array.isArray(value)
}

/**
 * 完整项目至少需要画布配置、请求全局配置和组件列表三个顶层字段。
 */
export const isCompleteProjectContent = (content: unknown): content is Record<string, unknown> => {
  if (!isPlainRecord(content)) return false
  return (
    isPlainRecord(content.editCanvasConfig) &&
    isPlainRecord(content.requestGlobalConfig) &&
    Array.isArray(content.componentList)
  )
}

/**
 * 空串/空白串按未初始化处理；非法 JSON 仍抛出，由调用方按加载失败处理。
 */
export const parseProjectContent = (rawContent: unknown): unknown => {
  if (typeof rawContent !== 'string') return rawContent
  if (rawContent.trim() === '') return undefined
  return JSON.parse(rawContent)
}

export type ProjectLoadPlan = { kind: 'empty' } | { kind: 'load'; content: Record<string, unknown> }

export const planProjectLoad = (rawContent: unknown): ProjectLoadPlan => {
  const content = parseProjectContent(rawContent)
  if (!isCompleteProjectContent(content)) return { kind: 'empty' }
  return { kind: 'load', content }
}

export type ProjectContentDefaults = {
  editCanvasConfig: unknown
  requestGlobalConfig: unknown
}

/**
 * 局部项目数据（如导入）可能缺少顶层字段，用 store 当前默认值补全后再走原加载逻辑。
 */
export const completeProjectContent = (content: unknown, defaults: ProjectContentDefaults): Record<string, unknown> => {
  const data: Record<string, unknown> = isPlainRecord(content) ? { ...content } : {}
  if (!isPlainRecord(data.editCanvasConfig)) data.editCanvasConfig = defaults.editCanvasConfig
  if (!isPlainRecord(data.requestGlobalConfig)) data.requestGlobalConfig = defaults.requestGlobalConfig
  if (!Array.isArray(data.componentList)) data.componentList = []
  return data
}
