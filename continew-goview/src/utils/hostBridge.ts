/**
 * ContiNew 宿主桥（iframe 侧）
 *
 * GoView 在 ContiNew 中只作为嵌入式运行时存在：不登录、不写 localStorage、不写 cookie。
 * 令牌由宿主页面通过 postMessage 注入，仅保存在本模块的内存变量中。
 *
 * 协议（continew-admin/memory/2026-12-04.md §4.4）：
 *   iframe -> parent: GOVIEW_READY / GOVIEW_AUTH_EXPIRED / GOVIEW_DIRTY / GOVIEW_SAVED / GOVIEW_ERROR / GOVIEW_PREVIEW
 *   parent -> iframe: GOVIEW_INIT / GOVIEW_TOKEN / GOVIEW_LOGOUT
 *
 * 安全约束：
 * - 入站消息必须同时通过 origin 与 event.source（window.parent）双重校验；
 * - 出站消息禁止 targetOrigin='*'，只发往已确认的宿主 origin；
 * - 令牌不进 URL、不进 localStorage、不进日志。
 */

/** 宿主注入的运行时上下文（不做任何持久化） */
export interface HostInitPayload {
  token: string
  tenantId?: string
  userId?: string
  mode?: 'design' | 'view'
  projectId?: string
  apiBase?: string
}

export enum HostMessageEnum {
  // iframe -> parent
  READY = 'GOVIEW_READY',
  AUTH_EXPIRED = 'GOVIEW_AUTH_EXPIRED',
  DIRTY = 'GOVIEW_DIRTY',
  SAVED = 'GOVIEW_SAVED',
  ERROR = 'GOVIEW_ERROR',
  PREVIEW = 'GOVIEW_PREVIEW',
  // parent -> iframe
  INIT = 'GOVIEW_INIT',
  TOKEN = 'GOVIEW_TOKEN',
  LOGOUT = 'GOVIEW_LOGOUT'
}

// ---------------------------------------------------------------------------
// 内存态（令牌的唯一存储位置）
// ---------------------------------------------------------------------------
let token = ''
let context: HostInitPayload | null = null
let handshaked = false
let hostOrigin = ''
let parentSource: Window | null = null
let dirty = false
let authNotifyAt = 0
const initListeners = new Set<(payload: HostInitPayload) => void>()
const logoutListeners = new Set<() => void>()

/** 握手等待超时（毫秒），超时后由路由守卫决定放行还是停留 */
export const HOST_INIT_TIMEOUT = 10000

// ---------------------------------------------------------------------------
// origin 校验
// ---------------------------------------------------------------------------

/** 构建期配置的宿主 origin */
const envHostOrigin = (): string => {
  const raw = import.meta.env?.VITE_HOST_ORIGIN || ''
  return String(raw).trim().replace(/\/+$/, '')
}

/**
 * * 期望的宿主 origin（已定部署形态：与 ContiNew Admin 同域，挂在 /goview/ 下）
 * 同源即 window.location.origin，无需依赖可被策略省略的 document.referrer。
 * 若日后改为独立子域部署，必须显式配置 VITE_HOST_ORIGIN——否则保持失败关闭
 * （停在等待页），而不是回退去相信 referrer。
 */
export const resolveHostOrigin = (): string => envHostOrigin() || window.location.origin

/**
 * * 入站消息校验：origin + source 双重
 */
const isTrustedMessage = (event: MessageEvent): boolean => {
  if (typeof event.data !== 'object' || event.data === null) return false
  // 顶层窗口不是 iframe，不存在宿主
  if (window.parent === window) return false
  // source 校验：只接受直接父窗口。同源部署下 origin 校验几乎恒真，
  // 因此 event.source 是真正的门禁，不可省略。
  if (event.source !== window.parent) return false
  if (!hostOrigin) return false
  return event.origin === hostOrigin
}

// ---------------------------------------------------------------------------
// 出站
// ---------------------------------------------------------------------------

/** 向宿主发送消息（锁定 origin，禁止 '*'） */
export const postToHost = (payload: Record<string, any>) => {
  if (!hostOrigin || !parentSource) return
  try {
    parentSource.postMessage(payload, hostOrigin)
  } catch (error) {
    console.warn('[goview] 宿主消息发送失败', error)
  }
}

/** 告知宿主运行时已就绪（可重复调用，宿主据此重发 GOVIEW_INIT） */
export const sendReady = () => {
  postToHost({ type: HostMessageEnum.READY })
}

/**
 * * 告知宿主令牌失效（带节流，避免并发 401 触发宿主重复 launch）
 */
export const sendAuthExpired = () => {
  const now = Date.now()
  if (now - authNotifyAt < 1000) return
  authNotifyAt = now
  // 令牌已失效，立即清出内存
  token = ''
  context = null
  handshaked = false
  postToHost({ type: HostMessageEnum.AUTH_EXPIRED })
}

/** 上报未保存状态（值未变化时不重复发送） */
export const sendDirty = (next: boolean) => {
  if (dirty === next) return
  dirty = next
  postToHost({ type: HostMessageEnum.DIRTY, dirty: next })
}

/** 上报保存成功 */
export const sendSaved = (at?: string) => {
  postToHost({ type: HostMessageEnum.SAVED, at: at || new Date().toISOString() })
}

/** 上报运行时错误 */
export const sendError = (code: number, message: string) => {
  postToHost({ type: HostMessageEnum.ERROR, code, message })
}

/**
 * * 请求宿主打开预览页
 * 嵌入式运行时没有宿主注入的会话令牌，独立预览地址无法通过路由守卫，
 * 因此预览必须交给宿主页（/reports/view）以 view 作用域令牌打开。
 */
export const sendPreview = (projectId: string) => {
  postToHost({ type: HostMessageEnum.PREVIEW, projectId })
}

// ---------------------------------------------------------------------------
// 入站
// ---------------------------------------------------------------------------

const clearToken = () => {
  token = ''
  context = null
  handshaked = false
}

const emitInit = (payload: HostInitPayload) => {
  initListeners.forEach(fn => {
    try {
      fn(payload)
    } catch (error) {
      console.error('[goview] GOVIEW_INIT 回调异常', error)
    }
  })
}

const handleInit = (data: HostInitPayload) => {
  if (typeof data.token !== 'string' || !data.token) {
    console.warn('[goview] GOVIEW_INIT 缺少 token，已忽略')
    return
  }
  token = data.token
  context = { ...data }
  handshaked = true
  emitInit(context)
}

/**
 * * 仅续期令牌（GOVIEW_TOKEN）
 * 令牌失效时 sendAuthExpired 会把 handshaked 置 false，因此续期必须同时恢复就绪态，
 * 否则路由守卫会一直判定未握手、把用户卡在等待页。
 */
const handleToken = (value: string) => {
  token = value
  handshaked = true
  if (!context) {
    context = { token: value }
    emitInit(context)
    return
  }
  context.token = value
  emitInit(context)
}

const handleMessage = (event: MessageEvent) => {
  if (!isTrustedMessage(event)) return
  const data = event.data as { type: string; token?: string }
  switch (data.type) {
    case HostMessageEnum.INIT:
      handleInit(data as HostInitPayload)
      break
    case HostMessageEnum.TOKEN:
      if (typeof data.token === 'string' && data.token) {
        handleToken(data.token)
      } else {
        sendAuthExpired()
      }
      break
    case HostMessageEnum.LOGOUT:
      clearToken()
      dirty = false
      logoutListeners.forEach(fn => {
        try {
          fn()
        } catch (error) {
          console.error('[goview] GOVIEW_LOGOUT 回调异常', error)
        }
      })
      break
    default:
      break
  }
}

// ---------------------------------------------------------------------------
// 对外读取
// ---------------------------------------------------------------------------

/** 当前内存令牌（请求拦截器的唯一来源） */
export const getHostToken = (): string => token

/** 宿主上下文（projectId/mode 等，未握手为 null） */
export const getHostContext = (): HostInitPayload | null => context

/** 是否已完成握手 */
export const isHostReady = (): boolean => handshaked && !!token

/** 宿主 origin（未识别为空串） */
export const getHostOrigin = (): string => hostOrigin

/** 是否运行在 iframe 中 */
export const isInIframe = (): boolean => window.parent !== window

/** 当前宿主会话模式，未握手按 design 处理（view 由宿主显式注入） */
export const getHostMode = (): 'design' | 'view' => (context?.mode === 'view' ? 'view' : 'design')

type InitWatcher = (payload: HostInitPayload) => void

/** 订阅握手完成；若已完成则立即回调。返回取消订阅函数 */
export const onHostInit = (watcher: InitWatcher): (() => void) => {
  initListeners.add(watcher)
  if (handshaked && context) {
    try {
      watcher(context)
    } catch (error) {
      console.error('[goview] GOVIEW_INIT 回调异常', error)
    }
  }
  return () => initListeners.delete(watcher)
}

/** 订阅宿主登出 */
export const onHostLogout = (watcher: () => void): (() => void) => {
  logoutListeners.add(watcher)
  return () => logoutListeners.delete(watcher)
}

/**
 * * 等待宿主握手
 * @returns true 表示已拿到令牌；false 表示超时或不在 iframe 内
 */
export const waitHostInit = (timeout = HOST_INIT_TIMEOUT): Promise<boolean> => {
  if (isHostReady()) return Promise.resolve(true)
  if (!isInIframe()) return Promise.resolve(false)
  return new Promise(resolve => {
    let settled = false
    const finish = (result: boolean) => {
      if (settled) return
      settled = true
      clearTimeout(timer)
      stop()
      resolve(result)
    }
    const stop = onHostInit(() => finish(true))
    const timer = setTimeout(() => finish(false), timeout)
    // 宿主可能早于本监听器就绪，补发 READY 请求重新注入
    sendReady()
  })
}

// ---------------------------------------------------------------------------
// 启动
// ---------------------------------------------------------------------------

let started = false

/** 安装宿主桥监听并通告 READY */
export const startHostBridge = () => {
  if (started) return
  started = true
  hostOrigin = resolveHostOrigin()
  if (!isInIframe()) {
    console.warn('[goview] 非嵌入式运行（无宿主窗口），运行时接口将因缺少令牌返回 401')
    return
  }
  parentSource = window.parent
  window.addEventListener('message', handleMessage)
  sendReady()
  // 宿主的 message 监听可能在 iframe onload 之前尚未注册，页面 load 后补发一次
  if (document.readyState === 'complete') {
    sendReady()
  } else {
    window.addEventListener('load', sendReady, { once: true })
  }
}
