// ContiNew 嵌入式运行时默认请求前缀
// 注意：本文件同时被 vite.config.ts（Node 环境）引用，因此这里只保留纯常量，
// 不能读取 import.meta.env；实际前缀由 src/api/axios.ts 结合 VITE_API_PREFIX 计算
export const axiosPre = '/api/goview/runtime'
