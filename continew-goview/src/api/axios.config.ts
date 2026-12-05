// ContiNew 嵌入式运行时不存在匿名接口：
// 登录态由宿主 postMessage 注入的短时令牌承载，任何运行时请求都必须带 Authorization。
// 保留导出以兼容既有引用，白名单必须保持为空。

// 接口白名单（免登录）—— 嵌入式运行时必须为空
export const fetchAllowList: string[] = []

// 接口黑名单
export const fetchBlockList: string[] = []
