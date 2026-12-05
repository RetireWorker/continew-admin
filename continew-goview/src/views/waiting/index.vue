<template>
  <div class="go-waiting">
    <div class="waiting-card">
      <n-spin v-if="!timeout" size="large" />
      <n-result v-else status="info" title="尚未收到宿主会话" description="请在 ContiNew 报表列表中重新打开该报表">
        <template #footer>
          <n-button type="primary" @click="retry">重新等待</n-button>
        </template>
      </n-result>
      <p v-if="!timeout" class="waiting-text">正在等待 ContiNew 宿主注入会话…</p>
    </div>
  </div>
</template>

<script lang="ts" setup>
import { ref, onUnmounted } from 'vue'
import { NSpin, NButton, NResult } from 'naive-ui'
import { waitHostInit, onHostInit, HOST_INIT_TIMEOUT } from '@/utils/hostBridge'
import { PageEnum } from '@/enums/pageEnum'
import router from '@/router'

const timeout = ref(false)

// 迟到的握手也要放行：回到宿主原本要打开的页面
const stopWatch = onHostInit(() => {
  timeout.value = false
  const redirect = router.currentRoute.value.query?.redirect as string
  router.replace(redirect ? decodeURIComponent(redirect) : { name: PageEnum.BASE_HOME_NAME })
})

onUnmounted(stopWatch)

const wait = async () => {
  timeout.value = false
  const ok = await waitHostInit(HOST_INIT_TIMEOUT)
  if (!ok) timeout.value = true
}

const retry = () => {
  wait()
}

wait()
</script>

<style lang="scss" scoped>
@include go(waiting) {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100vw;
  height: 100vh;
  @include background-image('background-image');
  .waiting-card {
    display: flex;
    flex-direction: column;
    align-items: center;
  }
  .waiting-text {
    margin-top: 16px;
    color: #999;
    font-size: 13px;
  }
}
</style>
