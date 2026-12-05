// ContiNew 运行时契约（/api/goview/runtime）**没有** `/sys/getOssInfo`：
// 上传由后端 FileService 完成并直接返回可访问 URL（见 project/upload 的 fileurl）。
// 原实现会在应用启动时匿名请求该接口，清空白名单后必然 401，进而误发 GOVIEW_AUTH_EXPIRED
// 触发宿主无限重新 launch，因此这里不再发起任何请求。

/**
 * * 初始化
 * 保留导出以兼容 App.vue 调用点；嵌入式运行时无需匿名初始化请求。
 */
export const useSystemInit = async () => {}
