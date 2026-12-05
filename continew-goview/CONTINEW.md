# ContiNew 嵌入式运行时改造说明

本仓库是 [`dromara/go-view`](https://gitee.com/dromara/go-view) `master-fetch` 2.2.9 的 fork，
改造目标：**去掉自有账号体系，作为 ContiNew Admin 的 iframe 嵌入式运行时**。

方案与后端契约见 `continew-admin/memory/2026-12-04.md`（§4 契约、§8 补丁清单）。

## 1. 运行时模型

```text
ContiNew Admin (React, 宿主)
  └─ iframe  GoView (本仓库, hash 路由)
        postMessage  GOVIEW_INIT / GOVIEW_TOKEN / GOVIEW_LOGOUT   ↓
                      GOVIEW_READY / GOVIEW_AUTH_EXPIRED / GOVIEW_DIRTY / GOVIEW_SAVED  ↑
        HTTP       /api/goview/runtime/**   Authorization: Bearer <短时 JWT>
```

- **无登录**：登录页、`/login` 路由、`sys/login`、`sys/logout`、`sys/getOssInfo` 全部删除。
- **令牌只在内存**：唯一存放点是 `src/utils/hostBridge.ts` 的模块变量；不写 `localStorage`、不写 cookie、不进 URL。
- **无匿名接口**：`fetchAllowList` 为空，任何运行时请求缺令牌即中止并通知宿主。

## 2. 环境变量

| 变量 | 作用 | 默认 |
|:--|:--|:--|
| `VITE_API_PREFIX` | 运行时接口前缀，参与 `baseURL` 拼接 | `/api/goview/runtime` |
| `VITE_BASE` | 部署子路径（Vite `base`） | `/goview/`（开发 `/`） |
| `VITE_HOST_ORIGIN` | 允许握手的宿主 origin | 空 → 取 `window.location.origin` |
| `VITE_PRO_PATH` | 生产 API 域名前缀 | 空（同源部署） |
| `VITE_DEV_PATH` | dev proxy 目标后端 | `http://127.0.0.1:8000` |

**部署形态已定：与 ContiNew Admin 同源，挂在子路径 `/goview/` 下**（非独立子域）。
因此 `VITE_BASE` 默认 `/goview/`（`.env` 与 `vite.config.ts` 双重兜底），
`baseURL = VITE_PRO_PATH + VITE_API_PREFIX` 在生产同源时即 `/api/goview/runtime`。

**`VITE_PRO_PATH` 禁止指向上游演示服**：该域名会收到宿主令牌，属于凭据外泄。

## 3. postMessage 协议实现

同源部署下 `event.origin` 校验几乎恒真（Admin 上任何页面的 origin 都相同），
**真正的门禁是 `event.source === window.parent`**：只有直接父窗口能注入令牌。
若日后改独立子域，必须显式配置 `VITE_HOST_ORIGIN`；未配置时保持失败关闭（停在等待页），
不回退去相信可被 referrer policy 省略的 `document.referrer`。

`src/utils/hostBridge.ts`：

- 入站校验：`event.source === window.parent` **且** `event.origin === hostOrigin`。两者缺一即丢弃，
  因此同源第三方 iframe 伪造的 `GOVIEW_INIT` 不会生效（已实测：兄弟 iframe 注入被忽略，仍停在等待页）。
- 出站校验：`postMessage(payload, hostOrigin)`，不使用 `targetOrigin='*'`。
- `GOVIEW_TOKEN` 续期同时恢复就绪态，否则令牌过期后路由守卫会把用户永久卡在等待页。
- `GOVIEW_AUTH_EXPIRED` 1 秒节流，避免并发 401 触发宿主重复 launch。

## 4. 路由与保存状态

- 未握手 → `#/waiting?redirect=<原路径>`，拿到令牌后自动返回；不跳登录。
- `GOVIEW_LOGOUT` → 回等待页并清除 dirty。
- `GOVIEW_DIRTY`：`src/hooks/useHostReport.hook.ts` 以「基线指纹 vs 当前指纹」判定。
  指纹**剔除动态数据源的 `option.dataset`**——接口/数据池轮询会把新数据写回 store，
  否则每次轮询都会误报未保存。基线在 `dataSyncFetch` 结束（成功或失败）与保存成功后重建。
- `GOVIEW_SAVED` 由保存成功触发；上游 `intervalDataSyncUpdate` 定时器保持关闭，保存只由用户显式发起。

## 5. 已移除的任意代码执行入口

原 GoView 把可执行 JS 存在项目 JSON 里，任何被导入/分享的报表文件都能读取宿主会话并调用运行时接口。
全部停用：

| 位置 | 原行为 | 现状 |
|:--|:--|:--|
| `src/api/http.ts` | `javascript:` 前缀 + `new Function` 求值参数 | 前缀分支删除，仅保留受限插值 `{{param}}` |
| `src/api/http.ts` | `new Function('return \`...\`')()` 拼 URL | `buildRuntimeUrl` 白名单校验 |
| `src/utils/utils.ts` | `newFunctionHandle` 执行数据过滤器 | 不再执行，原样透传并告警 |
| `src/utils/utils.ts` | `evalFn`（`var Fun = Function` 伪装）还原 `formatter` 函数 | 删除；`JSONParse` 退化为纯 `JSON.parse` |
| `src/hooks/useLifeHandler.hook.ts` | `new Function` / `Function()` 执行组件事件脚本 | 不再绑定任何动态事件 |
| `.../ChartDataMonacoEditor/index.vue` | `new Function` 预览过滤器结果 | 展示接口原始数据 + 停用提示 |
| `.../ChartEventBaseHandle`、`ChartEventAdvancedHandle` | `new AsyncFunction`（Function 构造器别名）校验语法 | 移除编译校验 |

> 序列化仍会把函数写成字符串（`JSONStringify`），但反序列化不再还原函数，导入的报表无法执行其中代码。
> 存量项目中的 `filter` / 事件脚本字段保留但不生效。

## 6. 自定义数据源地址白名单

`buildRuntimeUrl(origin, path)` 只接受同源运行时相对路径：

- 拒绝任何协议前缀（`javascript:`、`data:`、`http(s):`）、协议相对 `//host`、反斜杠 `\\host`；
- 拒绝 `..` 逃逸与控制字符（NUL/CR/LF/TAB）；
- 允许把同源绝对地址降级为相对路径（兼容历史配置里写死 origin 的项目）；
- 允许 `{{param}}` 取 `window.route.params` 的字符串/数字值并 `encodeURIComponent`。

## 7. 构建与部署

```bash
source ~/.nvm/nvm.sh && nvm use 18.18.0   # 仓库 vue-tsc 0.28 与 Node 22 不兼容
pnpm install
pnpm build                                # 产物 dist/，静态目录
```

- 生产 mock 关闭（`prodEnabled: false`），`mockjs` 不进产物。
- `vite-plugin-monaco-editor` 需传 `customDistPath`：其默认实现会把 `base` 再拼一次，
  产物落到 `dist/goview/monacoeditorwork` 而 `index.html` 引用 `/goview/monacoeditorwork`，
  子路径部署下 worker 必定 404。
- 同源子路径部署：把 `dist/` 挂在 `/goview/`，`VITE_BASE=/goview/`、`VITE_PRO_PATH=''`。

## 8. 数据集数据源（P0）

- 新增 `RequestDataTypeEnum.DATASET = 3`，与 AJAX（1）、数据池（2）分开持久化，旧项目内容不受影响。
- 图表 request 固定写入 `requestHttpType=get`、`requestUrl=/api/goview/runtime/dataset/{code}`，
  参数保存在 `requestParams.Params`（值按查询串字符串持久化）。
- 数据集下拉调用 design 作用域的 `GET /api/goview/runtime/dataset/options?keyword=`，
  选项展示 `name`，值取 `code`；远程搜索 300ms 防抖。
- 选中数据集后按 `params[].type` 生成输入项（`number` / `date` / `boolean` / 文本），
  必填项带 `*`，无已存值时填充 `defaultValue`。
- 「测试」直接调用同一 `requestUrl`，成功后将接口 `data` 原样写入 `option.dataset`，
  展示返回列名与行数；失败展示后端 `message`（兼容历史 `msg`）。
- 重新打开项目时从 `requestUrl` 解析 `code` 并回填下拉与参数；数据集不存在或无权访问时
  保留原请求配置并提示，不静默清空。

## 9. 已知限制

- **必须运行在宿主 iframe 内**。直接打开构建产物（或分享链接）会停在等待页——
  匿名预览属于 P2 的 `/api/goview/public`，本期不做。
- 「快捷请求」下拉里的 18 个 `/mock/**` 示例（`RequestTargetConfig/index.vue`）在本 fork 中不可用：
  地址白名单只放行 `/api/goview/runtime/**`，且生产包内不含 mock。选中后会被 `buildRuntimeUrl` 拒绝并提示
  「仅允许同源运行时接口地址」，属于预期安全行为。若要恢复，需把这些示例改为运行时相对地址或整体移除该列表。
- 保存冲突（后端 409）当前只提示通用失败，未做冲突合并（P2）。
- `GOVIEW_ERROR` 通道已实现但未接入全局错误上报。
- 未做端到端联调：后端 `continew-plugin-goview` 与宿主 `GoviewFrame` 尚未落地，
  本轮验证使用本地模拟后端 + headless Chrome。
