import { CreateComponentType, CreateComponentGroupType } from '@/packages/index.d'
import * as echarts from 'echarts'

// 项目提供的npm 包变量
export const npmPkgs = { echarts }

// 事件脚本停用提示（每个会话只提示一次）
let warned = false
const warnEventDisabled = (chartConfig: CreateComponentType | CreateComponentGroupType) => {
  if (warned) return
  const events = chartConfig.events
  const hasScript =
    !!events &&
    ([...Object.values(events.baseEvent || {}), ...Object.values(events.advancedEvents || {})] as string[]).some(
      item => typeof item === 'string' && item.trim() !== ''
    )
  if (!hasScript) return
  warned = true
  console.warn('[goview] 组件自定义事件脚本已在嵌入式运行时中停用（禁止执行项目内置代码）')
}

// 组件事件处理 hook
export const useLifeHandler = (chartConfig: CreateComponentType | CreateComponentGroupType) => {
  if (!chartConfig.events) return {}

  // 原实现用 new Function / Function 构造器执行项目 JSON 中的事件脚本，
  // 任何导入或分享的报表文件都能拿到宿主会话并调用运行时接口，属于任意代码执行入口。
  // 嵌入式运行时不再绑定任何动态事件，仅保留提示，存量脚本原样保存在项目数据里。
  warnEventDisabled(chartConfig)
  return {}
}
