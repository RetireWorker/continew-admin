import axios, { AxiosResponse, AxiosRequestConfig, Axios, AxiosError, InternalAxiosRequestConfig } from 'axios'
import { ResultEnum } from '@/enums/httpEnum'
import { ErrorPageNameMap } from '@/enums/pageEnum'
import { axiosPre } from '@/settings/httpSetting'
import { redirectErrorPage, isPreview } from '@/utils'
import { fetchAllowList } from './axios.config'
import { getHostToken, sendAuthExpired } from '@/utils/hostBridge'
import includes from 'lodash/includes'

export interface MyResponseType<T> {
  code: ResultEnum
  data: T
  message: string
}

export interface MyRequestInstance extends Axios {
  <T = any>(config: AxiosRequestConfig): Promise<MyResponseType<T>>
}

/**
 * * baseURL = VITE_PRO_PATH + VITE_API_PREFIX
 * - VITE_API_PREFIX 未配置时回落到 src/settings/httpSetting.ts 的默认前缀
 * - 开发环境固定留空，走 vite dev proxy（vite.config.ts 已按同一前缀代理到 VITE_DEV_PATH）
 * - 生产同源部署把 VITE_PRO_PATH 配成空串，即为 `/api/goview/runtime`
 */
const runtimePrefix = import.meta.env.VITE_API_PREFIX || axiosPre

const axiosInstance = axios.create({
  baseURL: `${import.meta.env.PROD ? import.meta.env.VITE_PRO_PATH || '' : ''}${runtimePrefix}`,
  timeout: ResultEnum.TIMEOUT
}) as unknown as MyRequestInstance

/** ContiNew Sa-Token 约定：Authorization: Bearer <token> */
const authHeader = (token: string) => `Bearer ${token}`

axiosInstance.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    // 白名单校验（嵌入式运行时白名单为空，保留逻辑以兼容显式配置）
    if (includes(fetchAllowList, config.url)) return config
    // 令牌只来自宿主桥内存，绝不读 localStorage / cookie
    const token = getHostToken()
    if (!token) {
      // 无令牌：直接通知宿主重新 launch，请求不必发出（避免污染后端日志）
      sendAuthExpired()
      return Promise.reject(new AxiosError('goview host token missing', 'ERR_GOVIEW_NO_TOKEN', config))
    }
    config.headers['Authorization'] = authHeader(token)
    return config
  },
  (error: AxiosError) => {
    return Promise.reject(error)
  }
)

// 响应拦截器
axiosInstance.interceptors.response.use(
  (res: AxiosResponse) => {
    // 预览页面错误不进行处理
    if (isPreview()) {
      return Promise.resolve(res.data)
    }
    const { code } = res.data as { code: number }

    if (code === undefined || code === null) return Promise.resolve(res.data)

    // 成功
    if (code === ResultEnum.SUCCESS) {
      return Promise.resolve(res.data)
    }

    // 登录过期：交给宿主重新握手，运行时自身不跳登录、不写 localStorage
    if (code === ResultEnum.TOKEN_OVERDUE) {
      sendAuthExpired()
      return Promise.resolve(res.data)
    }

    // 固定错误码重定向
    if (ErrorPageNameMap.get(code)) {
      redirectErrorPage(code)
      return Promise.resolve(res.data)
    }

    // 提示错误（后端契约使用 message，历史接口使用 msg）
    window['$message'].error(window['$t']((res.data as any).message || (res.data as any).msg))
    return Promise.resolve(res.data)
  },
  (err: AxiosError) => {
    const status = err.response?.status
    switch (status) {
      case 401:
        // 令牌过期/无效 -> 通知宿主重新 launch（由宿主决定是否退出 Sa-Token 会话）
        sendAuthExpired()
        return Promise.reject(err)
      case 403:
        // 越权（例如 view 令牌访问草稿）：不重握手，交由调用方提示
        return Promise.reject(err)

      default:
        return Promise.reject(err)
    }
  }
)

export default axiosInstance
