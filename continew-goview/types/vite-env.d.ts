/// <reference types="vite/client" />

interface ImportMetaEnv {
  // 端口
  VITE_DEV_PORT: string;
  // 开发地址
  VITE_DEV_PATH: string
  // 生产地址
  VITE_PRO_PATH: string
  // 运行时接口前缀（默认 /api/goview/runtime）
  VITE_API_PREFIX: string
  // 部署子路径（默认 /）
  VITE_BASE: string
  // 允许握手的 ContiNew 宿主 origin（留空回退 referrer/同源）
  VITE_HOST_ORIGIN: string
}
