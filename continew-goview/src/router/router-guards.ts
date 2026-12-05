import { Router } from 'vue-router';
import { PageEnum } from '@/enums/pageEnum'
import { isHostReady, waitHostInit } from '@/utils/hostBridge'

// 首帧短暂等待宿主注入，避免正常握手也闪一次等待页
const FIRST_WAIT = 1500

// 无需宿主会话即可访问的路由（等待页与错误页）
const routerAllowList = [
  // 等待宿主注入
  PageEnum.GOVIEW_WAITING_NAME,
  // 错误页
  PageEnum.ERROR_PAGE_NAME_404,
  PageEnum.ERROR_PAGE_NAME_403,
  PageEnum.ERROR_PAGE_NAME_500
]

export function createRouterGuards(router: Router) {
  // 前置
  router.beforeEach(async (to, from, next) => {
    // http://localhost:3000/#/chart/preview/792622755697790976?t=123
    // 把外部动态参数放入window.route.params，后续API动态接口可以用window.route?.params?.t来拼接参数
    // @ts-ignore
    if (!window.route) window.route = {params: {}}
    // @ts-ignore
    Object.assign(window.route.params, to.query)

    const Loading = window['$loading'];
    Loading && Loading.start();
    const isErrorPage = router.getRoutes().findIndex((item) => item.name === to.name);
    if (isErrorPage === -1) {
      next({ name: PageEnum.ERROR_PAGE_NAME_404 })
      return
    }

    // 嵌入式运行时：未与宿主握手则停留在“等待宿主”页，不再跳登录
    // @ts-ignore
    if (!routerAllowList.includes(to.name) && !isHostReady()) {
      // 短暂等待一次；宿主仍未注入则落到等待页（等待页会继续等并带 redirect 返回）
      await waitHostInit(FIRST_WAIT)
      if (!isHostReady()) {
        next({ name: PageEnum.GOVIEW_WAITING_NAME, query: { redirect: encodeURIComponent(to.fullPath) } })
        return
      }
    }
    next()
  })

  router.afterEach((to, _, failure) => {
    const Loading = window['$loading'];
    document.title = (to?.meta?.title as string) || document.title;
    Loading && Loading.finish();
  })

  // 错误
  router.onError((error) => {
    console.log(error, '路由错误');
  });
}
