import { watch, WatchStopHandle } from 'vue'
import debounce from 'lodash/debounce'
import { useChartEditStore } from '@/store/modules/chartEditStore/chartEditStore'
import { ChartEditStoreEnum } from '@/store/modules/chartEditStore/chartEditStore.d'
import { RequestDataTypeEnum } from '@/enums/httpEnum'
import { sendDirty, sendSaved, getHostMode } from '@/utils/hostBridge'

/**
 * * 宿主未保存状态上报（GOVIEW_DIRTY / GOVIEW_SAVED）
 *
 * 上游 GoView 不计算「是否脏」：它靠 intervalDataSyncUpdate 定时无条件保存（该定时任务在本 fork
 * 中已被关闭，保存只由用户显式触发）。嵌入式场景由宿主决定何时离开页面，因此运行时必须自己给出
 * dirty 信号。
 *
 * 判定方式是「基线指纹 vs 当前指纹」，而不是简单的变更闩锁：接口/数据池组件轮询时会把最新数据
 * 写回 store（packages 内组件直接改 props.chartConfig.option.dataset），若不过滤，每次轮询都会
 * 被误判为「用户改了东西」。因此指纹剔除动态数据的 option.dataset，静态数据的 dataset 由用户编辑，
 * 仍然计入。
 */

type ChartEditStore = ReturnType<typeof useChartEditStore>

let dirty = false
let baseline: string | null = null
let stoppers: WatchStopHandle[] = []

/**
 * * 参与保存的数据指纹（剔除轮询写入的动态 dataset）
 * 注意：getStorageInfo 是 action（需调用），不是 getter
 */
const fingerprint = (store: ChartEditStore): string => {
  const storage = store.getStorageInfo()
  const componentList = (storage[ChartEditStoreEnum.COMPONENT_LIST] || []).map((item: any) => {
    if (!item) return item
    const dynamic = item.request && item.request.requestDataType !== RequestDataTypeEnum.STATIC
    if (!dynamic || !item.option) return item
    const option = { ...item.option }
    delete option.dataset
    return { ...item, option }
  })
  return JSON.stringify({
    [ChartEditStoreEnum.EDIT_CANVAS_CONFIG]: storage[ChartEditStoreEnum.EDIT_CANVAS_CONFIG],
    [ChartEditStoreEnum.REQUEST_GLOBAL_CONFIG]: storage[ChartEditStoreEnum.REQUEST_GLOBAL_CONFIG],
    componentList
  })
}

const evaluate = (store: ChartEditStore) => {
  // 已脏则无需再算；基线未建立（首次加载未完成）前不判定
  if (dirty || baseline === null) return
  if (fingerprint(store) === baseline) return
  dirty = true
  sendDirty(true)
}

/**
 * * 建立/重置基线
 * 首次数据加载完成与保存成功后调用；重置即代表「当前状态与后端一致」
 */
export const resetDirtyBaseline = () => {
  const store = useChartEditStore()
  try {
    baseline = fingerprint(store)
  } catch (error) {
    // 极端数据（循环引用等）无法序列化时保守地认为没有变更，等待下一次可比较的时机
    baseline = null
    return
  }
  if (!dirty) return
  dirty = false
  sendDirty(false)
}

/** 保存成功上报 */
export const notifyHostSaved = () => {
  resetDirtyBaseline()
  sendSaved()
}

/** 是否处于未保存状态 */
export const isDirty = () => dirty

/**
 * * 启动未保存状态监听（仅 design 模式，view 只读）
 * 在工作台组件 setup 中调用。watch 绑定在组件作用域上，重新进入工作台必须重新注册，
 * 因此这里先释放上一轮的监听再建立新的（基线由 dataSyncFetch 完成后重建）。
 * 求值做防抖：轮询会持续改写 store，避免每次都序列化整个项目。
 */
export const startHostReport = () => {
  if (getHostMode() !== 'design') return
  stoppers.forEach(stop => stop())
  stoppers = []
  const store = useChartEditStore()
  // 基线由 dataSyncFetch 完成后显式建立，此处不预设，避免把加载过程当成用户编辑
  const evaluateDebounced = debounce(() => evaluate(store), 500)
  stoppers.push(watch(() => store.getComponentList, evaluateDebounced, { deep: true }))
  stoppers.push(watch(() => store.getEditCanvasConfig, evaluateDebounced, { deep: true }))
  stoppers.push(watch(() => store.getRequestGlobalConfig, evaluateDebounced, { deep: true }))
}
