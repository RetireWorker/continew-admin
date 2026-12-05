import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import { resolve } from 'path'
import { OUTPUT_DIR, brotliSize, chunkSizeWarningLimit, terserOptions, rollupOptions } from './build/constant'
import viteCompression from 'vite-plugin-compression'
import { axiosPre } from './src/settings/httpSetting'
import { viteMockServe } from 'vite-plugin-mock'
import monacoEditorPlugin from 'vite-plugin-monaco-editor'

function pathResolve(dir: string) {
  return resolve(process.cwd(), '.', dir)
}

export default ({ mode }) => {
  const env = loadEnv(mode, process.cwd())
  // 已定部署形态：同源子路径 /goview/（非独立子域）。
  // 环境变量缺省时，生产构建直接落到 /goview/，开发保持根路径便于 pnpm dev。
  const baseUrl = env.VITE_BASE || (mode === 'production' ? '/goview/' : '/')
  // 运行时接口前缀，默认取 src/settings/httpSetting.ts 的常量
  const apiPrefix = env.VITE_API_PREFIX || axiosPre

  return defineConfig({
  base: baseUrl,
  // 路径重定向
  resolve: {
    alias: [
      {
        find: /\/#\//,
        replacement: pathResolve('types')
      },
      {
        find: '@',
        replacement: pathResolve('src')
      },
      {
        find: 'vue-i18n',
        replacement: 'vue-i18n/dist/vue-i18n.cjs.js' //解决i8n警告
      }
    ],
    dedupe: ['vue']
  },
  // 全局 css 注册
  css: {
    preprocessorOptions: {
      scss: {
        javascriptEnabled: true,
        additionalData: `@import "src/styles/common/style.scss";`
      }
    }
  },
  // 开发服务器配置
  server: {
    host: true,
    open: true,
    port: 3000,
    proxy: {
      [apiPrefix]: {
        // @ts-ignore
        target: env.VITE_DEV_PATH,
        changeOrigin: true,
        // 生产由网关把 /api 前缀剥掉再转发（后端真实路径是 /goview/runtime/**），
        // 开发直连后端必须做同样的剥离，否则会落到 Admin 的 Sa-Token 鉴权上。
        rewrite: path => path.replace(/^\/api(?=\/)/, ''),
        ws: true,
        secure: true,
      }
    }
  },
  define: {
    // enable hydration mismatch details in production build
    __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: 'true'
  },
  plugins: [
    vue({
      template: {
        compilerOptions: {
          // 排除 iconify 图标影子组件编译报错
          isCustomElement: tag => tag.startsWith('iconify-icon')
        }
      }
    }),
    monacoEditorPlugin({
      languageWorkers: ['editorWorkerService', 'typescript', 'json', 'html'],
      // 默认实现会把 base 再拼一次，产物落到 dist/goview/monacoeditorwork，
      // 而 index.html 引用的是 /goview/monacoeditorwork（即 dist/monacoeditorwork）——
      // 子路径部署时 worker 必定 404。这里显式忽略 base，让产物与引用对齐。
      customDistPath: (root: string, outDir: string) => resolve(root, outDir, 'monacoeditorwork')
    }),
    viteMockServe({
      mockPath: '/src/api/mock',
      // 开发打包开关
      localEnabled: true,
      // 生产打包开关：运行时对接 ContiNew 后端，禁止把 mock 数据打进生产包
      prodEnabled: false,
      // 打开后，可以读取 ts 文件模块。 请注意，打开后将无法监视.js 文件
      supportTs: true,
      // 监视文件更改
      watchFiles: true
    }),
    // 压缩
    viteCompression({
      verbose: true,
      disable: false,
      threshold: 10240,
      algorithm: 'gzip',
      ext: '.gz'
    })
  ],
  build: {
    target: 'es2020',
    outDir: OUTPUT_DIR,
    // minify: 'terser', // 如果需要用terser混淆，可打开这两行
    // terserOptions: terserOptions,
    rollupOptions: rollupOptions,
    reportCompressedSize: brotliSize,
    chunkSizeWarningLimit: chunkSizeWarningLimit
  }
  })
}
