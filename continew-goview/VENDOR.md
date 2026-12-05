# GoView fork 源码快照

本目录是 GoView 大屏设计器的 **ContiNew 定制 fork**，以源码快照方式纳入本仓，
便于与后端插件、宿主页同版本追溯和部署。

## 来源

| 项 | 值 |
|:--|:--|
| 上游 | [`dromara/go-view`](https://gitee.com/dromara/go-view) `master-fetch` 2.2.9 |
| 上游基线 | `5ab05b43`（Merge branch 'dev' into master-fetch） |
| fork 快照 | `20fc42b8`（`feat: 新增数据集数据源与参数回填`） |
| 快照范围 | 仅 git 跟踪文件，不含 `node_modules/`、`dist/` |

快照包含以下 ContiNew 改造提交：

1. `13f5a88b` 开发代理剥离 `/api` 前缀，与生产网关转发一致
2. `023ed064` 空或不完整项目内容按新建空画布加载
3. `10e89cfc` 预览按钮交由宿主打开（`GOVIEW_PREVIEW`）
4. `20fc42b8` 数据集数据源与参数回填

更早的运行时改造（宿主握手、移除登录与 `new Function`、请求前缀收敛）
见快照内的 `CONTINEW.md`；接口契约见 `../memory/2026-12-04.md`。

## 构建

```bash
# Node 18.18.0 + pnpm 8.15.9
pnpm install --frozen-lockfile
pnpm build          # 产物 dist/，部署到 Admin 同源子路径 /goview/
```

## 维护约定

- **不要在本目录直接开发**：改动先落在 fork 仓库，再整体导出新快照，避免两边分叉。
- 更新快照时同步修改上表的 fork 提交号与改造提交清单。
- 本目录按原字节保存（`.gitattributes` 已设 `continew-goview/** -text`），不参与本仓 LF 重写。
