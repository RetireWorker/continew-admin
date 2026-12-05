import axiosInstance from './axios'
import {
  RequestHttpEnum,
  ContentTypeEnum,
  RequestBodyEnum,
  RequestDataTypeEnum,
  RequestContentTypeEnum,
  RequestParamsObjType
} from '@/enums/httpEnum'
import type { RequestGlobalConfigType, RequestConfigType } from '@/store/modules/chartEditStore/chartEditStore.d'

// ContiNew 嵌入式运行时唯一允许的数据源地址前缀（同源相对路径）
const RUNTIME_API_PREFIX = '/api/goview/runtime'
// 允许的模板占位符形如 {{key}}，只从路由参数取值
const TEMPLATE_TOKEN = /\{\{\s*([A-Za-z0-9_.]+)\s*\}\}/g

/**
 * * 校验并归一化自定义数据源地址
 * 只允许指向运行时网关的同源相对路径：禁止绝对 URL（含协议相对 `//host`）、
 * 禁止任何协议前缀（javascript:、data:、http: 等），禁止跨源。
 * @returns 合法则返回归一化路径，否则返回 null
 */
export const resolveRuntimeUrl = (url: string): string | null => {
  const raw = (url || '').trim()
  if (!raw) return null
  // 含协议或协议相对写法一律拒绝
  if (/^[a-z][a-z0-9+.-]*:/i.test(raw) || raw.startsWith('//') || raw.startsWith('\\')) return null
  // 必须是指定网关下的相对路径
  if (!raw.startsWith(RUNTIME_API_PREFIX)) return null
  // 归一化：折叠多余斜杠，禁止 .. 逃逸
  const normalized = raw.replace(/\/{2,}/g, '/')
  if (normalized.split('/').some(segment => segment === '..')) return null
  // 控制字符（NUL / CR / LF / TAB 等）可能被服务端或代理重新切分，直接拒绝
  // eslint-disable-next-line no-control-regex
  if (/[\u0000-\u001f\u007f]/.test(normalized)) return null
  return normalized
}

/**
 * * 受限插值：仅把 `{{param}}` 替换为路由参数中的纯量值，其余原样返回
 * 替代原先的 `new Function('return \`...\`')()`，避免执行任意代码
 */
const interpolateUrl = (template: string): string => {
  const params = ((window as any).route?.params || {}) as Record<string, unknown>
  return template.replace(TEMPLATE_TOKEN, (_match, key: string) => {
    const value = params[key]
    if (value === undefined || value === null) return ''
    if (typeof value !== 'string' && typeof value !== 'number') return ''
    return encodeURIComponent(String(value))
  })
}

/**
 * * 解析自定义数据源最终地址
 * 允许 `requestOriginUrl` 为同源 origin（会被剥离），其余跨源/协议地址一律拒绝
 * @returns 合法的运行时相对路径，非法返回 null
 */
export const buildRuntimeUrl = (origin: string | undefined, path: string | undefined): string | null => {
  const candidate = `${origin || ''}${path || ''}`.trim()
  if (!candidate) return null
  // 同源绝对地址降级为相对路径，便于兼容历史项目里写死 origin 的配置
  if (/^[a-z][a-z0-9+.-]*:/i.test(candidate) || candidate.startsWith('//')) {
    try {
      const url = new URL(candidate, window.location.origin)
      if (url.origin !== window.location.origin) return null
      return resolveRuntimeUrl(`${url.pathname}${url.search}${url.hash}`)
    } catch (error) {
      return null
    }
  }
  return resolveRuntimeUrl(interpolateUrl(candidate))
}

/**
 * axios 实例的 baseURL 已经是 RUNTIME_API_PREFIX，透传相对路径避免前缀重复。
 * 对外持久化的 requestUrl 仍保留完整 `/api/goview/runtime/**` 地址。
 */
const toAxiosRuntimePath = (url: string): string => {
  if (url === RUNTIME_API_PREFIX) return '/'
  if (url.startsWith(`${RUNTIME_API_PREFIX}/`)) return url.slice(RUNTIME_API_PREFIX.length)
  return url
}

export const get = <T = any>(url: string, params?: object) => {
  return axiosInstance<T>({
    url: url,
    method: RequestHttpEnum.GET,
    params: params,
  })
}

export const post = <T = any>(url: string, data?: object, headersType?: string) => {
  return axiosInstance<T>({
    url: url,
    method: RequestHttpEnum.POST,
    data: data,
    headers: {
      'Content-Type': headersType || ContentTypeEnum.JSON
    }
  })
}

export const patch = <T = any>(url: string, data?: object, headersType?: string) => {
  return axiosInstance<T>({
    url: url,
    method: RequestHttpEnum.PATCH,
    data: data,
    headers: {
      'Content-Type': headersType || ContentTypeEnum.JSON
    }
  })
}

export const put = <T = any>(url: string, data?: object, headersType?: ContentTypeEnum) => {
  return axiosInstance<T>({
    url: url,
    method: RequestHttpEnum.PUT,
    data: data,
    headers: {
      'Content-Type': headersType || ContentTypeEnum.JSON
    }
  })
}

export const del = <T = any>(url: string, params?: object) => {
  return axiosInstance<T>({
    url: url,
    method: RequestHttpEnum.DELETE,
    params
  })
}

// 获取请求函数，默认get
export const http = (type?: RequestHttpEnum) => {
  switch (type) {
    case RequestHttpEnum.GET:
      return get

    case RequestHttpEnum.POST:
      return post

    case RequestHttpEnum.PATCH:
      return patch

    case RequestHttpEnum.PUT:
      return put

    case RequestHttpEnum.DELETE:
      return del

    default:
      return get
  }
}
/**
 * * 递归处理请求参数
 * 原实现支持 `javascript:` 前缀动态执行代码，属于任意代码执行入口，已随嵌入式改造移除；
 * 现在只递归遍历对象并原样保留字符串（仅做 `{{param}}` 受限插值）。
 */
export const translateStr = (target: string | Record<any, any>) => {
  if (typeof target === 'string') {
    // 不再执行 `javascript:` 代码，字符串参数原样透传
    return target
  }
  if (target === null || target === undefined || typeof target !== 'object') {
    return target
  }
  for (const key in target) {
    if (Object.prototype.hasOwnProperty.call(target, key)) {
      const subTarget = target[key]
      target[key] = translateStr(subTarget)
    }
  }
  return target
}

/**
 * * 自定义请求
 * @param targetParams 当前组件参数
 * @param globalParams 全局参数
 */
export const customizeHttp = (targetParams: RequestConfigType, globalParams: RequestGlobalConfigType) => {
  if (!targetParams || !globalParams) {
    return
  }
  // 全局
  const {
    // 全局请求源地址
    requestOriginUrl,
    // 全局请求内容
    requestParams: globalRequestParams
  } = globalParams

  // 目标组件（优先级 > 全局组件）
  const {
    // 请求地址
    requestUrl,
    // 普通 / sql
    requestContentType,
    // 获取数据的方式
    requestDataType,
    // 请求方式 get/post/del/put/patch
    requestHttpType,
    // 请求体类型 none / form-data / x-www-form-urlencoded / json /xml
    requestParamsBodyType,
    // SQL 请求对象
    requestSQLContent,
    // 请求内容 params / cookie / header / body: 同 requestParamsBodyType
    requestParams: targetRequestParams
  } = targetParams

  // 静态排除
  if (requestDataType === RequestDataTypeEnum.STATIC) return

  if (!requestUrl) {
    return
  }

  // 处理头部
  let headers: RequestParamsObjType = {
    ...globalRequestParams.Header,
    ...targetRequestParams.Header
  }
  headers = translateStr(headers)

  // data 参数
  let data: RequestParamsObjType | FormData | string = {}
  // params 参数
  let params: RequestParamsObjType = { ...targetRequestParams.Params }
  params = translateStr(params)
  // form 类型处理
  let formData: FormData = new FormData()
  // 类型处理

  switch (requestParamsBodyType) {
    case RequestBodyEnum.NONE:
      break

    case RequestBodyEnum.JSON:
      headers['Content-Type'] = ContentTypeEnum.JSON
      data = translateStr(targetRequestParams.Body['json'])
      // 原先支持 'javascript:' 动态拼接，现仅按 JSON 解析，失败则原样透传字符串
      if (typeof data === 'string') {
        try {
          data = JSON.parse(data)
        } catch (error) {
          console.warn('[goview] JSON 请求体解析失败，按原文发送')
        }
      }
      // json 赋值给 data
      break

    case RequestBodyEnum.XML:
      headers['Content-Type'] = ContentTypeEnum.XML
      // xml 字符串赋值给 data
      data = translateStr(targetRequestParams.Body['xml'])
      break

    case RequestBodyEnum.X_WWW_FORM_URLENCODED: {
      headers['Content-Type'] = ContentTypeEnum.FORM_URLENCODED
      const bodyFormData = targetRequestParams.Body['x-www-form-urlencoded']
      for (const i in bodyFormData) formData.set(i, translateStr(bodyFormData[i]))
      // FormData 赋值给 data
      data = formData
      break
    }

    case RequestBodyEnum.FORM_DATA: {
      headers['Content-Type'] = ContentTypeEnum.FORM_DATA
      const bodyFormUrlencoded = targetRequestParams.Body['form-data']
      for (const i in bodyFormUrlencoded) {
        formData.set(i, translateStr(bodyFormUrlencoded[i]))
      }
      // FormData 赋值给 data
      data = formData
      break
    }
  }

  // sql 处理
  if (requestContentType === RequestContentTypeEnum.SQL) {
    headers['Content-Type'] = ContentTypeEnum.JSON
    data = requestSQLContent
  }

  try {
    const url = buildRuntimeUrl(requestOriginUrl, requestUrl)
    if (!url) {
      window['$message'].error('仅允许同源运行时接口地址（/api/goview/runtime/**）')
      return
    }
    return axiosInstance({
        url: toAxiosRuntimePath(url),
        method: requestHttpType,
        data,
        params,
        headers
    })
  } catch (error) {
    console.log(error)
    window['$message'].error('URL地址格式有误！')
  }
}
