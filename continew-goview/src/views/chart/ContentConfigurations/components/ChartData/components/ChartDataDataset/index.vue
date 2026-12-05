<template>
  <div class="go-chart-configurations-data-dataset">
    <setting-item-box name="数据集" :alone="true">
      <n-select
        :value="selectedCode"
        :options="selectOptions"
        :loading="optionsLoading"
        filterable
        remote
        placeholder="输入名称或编码搜索数据集"
        @focus="focusHandle"
        @search="searchHandle"
        @update:value="selectHandle"
      />
      <n-space v-if="selectedDataset" :size="6" class="dataset-meta">
        <n-tag :bordered="false" size="small" type="info">{{ selectedDataset.code }}</n-tag>
        <n-text :depth="3">
          最大返回 {{ selectedDataset.maxRows != null ? selectedDataset.maxRows : '未限制' }} 行
        </n-text>
      </n-space>
      <n-alert
        v-if="notice"
        class="dataset-notice"
        :type="noticeType"
        :show-icon="true"
        closable
        @close="notice = ''"
      >
        {{ notice }}
        <n-button v-if="noticeRetryable" text type="primary" size="tiny" @click="retryRestore">重试</n-button>
      </n-alert>
      <n-alert v-if="optionsError" class="dataset-notice" type="error" :show-icon="true">
        数据集列表加载失败：{{ optionsError }}
        <n-button text type="primary" size="tiny" @click="loadOptions(currentKeyword)">重试</n-button>
      </n-alert>
    </setting-item-box>

    <setting-item-box v-if="datasetParams.length" name="参数" :alone="true">
      <div class="dataset-params">
        <div v-for="param in datasetParams" :key="param.name" class="dataset-param">
          <div class="dataset-param-label">
            <n-text>{{ param.name }}</n-text>
            <n-text v-if="param.required" type="error">*</n-text>
            <n-tag :bordered="false" size="tiny">{{ param.type || 'text' }}</n-tag>
          </div>
          <n-input
            v-if="inputKind(param) === 'text'"
            :value="asText(paramValues[param.name])"
            size="small"
            clearable
            @update:value="value => setParam(param.name, value)"
          />
          <n-input-number
            v-else-if="inputKind(param) === 'number'"
            :value="asNumber(paramValues[param.name])"
            size="small"
            clearable
            style="width: 100%"
            @update:value="value => setParam(param.name, value)"
          />
          <n-date-picker
            v-else-if="inputKind(param) === 'date'"
            :formatted-value="asDate(paramValues[param.name])"
            value-format="yyyy-MM-dd"
            type="date"
            size="small"
            clearable
            style="width: 100%"
            @update:formatted-value="value => setParam(param.name, value || '')"
          />
          <n-switch
            v-else
            :value="asBoolean(paramValues[param.name])"
            size="small"
            @update:value="value => setParam(param.name, value)"
          />
        </div>
      </div>
    </setting-item-box>

    <setting-item-box :alone="true">
      <template #name>
        测试
        <n-tooltip trigger="hover">
          <template #trigger>
            <n-icon size="21" :depth="3">
              <help-outline-icon />
            </n-icon>
          </template>
          直接调用运行时数据集接口，成功后将原始数据写入 dataset
        </n-tooltip>
      </template>
      <n-button type="primary" ghost :loading="testLoading" :disabled="!selectedDataset" @click="sendHandle">
        <template #icon>
          <n-icon>
            <flash-icon />
          </n-icon>
        </template>
        发送请求
      </n-button>
    </setting-item-box>

    <n-alert v-if="testError" class="dataset-notice" type="error" :show-icon="true">
      {{ testError }}
    </n-alert>

    <n-card v-if="testResult" size="small" class="dataset-result">
      <n-space vertical :size="8">
        <n-text>返回 {{ testResult.rowCount }} 行，{{ testResult.columns.length }} 列</n-text>
        <n-space v-if="testResult.columns.length" :size="6">
          <n-tag v-for="column in testResult.columns" :key="column" :bordered="false" size="small">
            {{ column }}
          </n-tag>
        </n-space>
        <n-text v-else :depth="3">返回结果没有可展示的列</n-text>
      </n-space>
    </n-card>

    <go-skeleton :load="testLoading" :repeat="2"></go-skeleton>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, toRaw, watch } from 'vue'
import debounce from 'lodash/debounce'
import { icon } from '@/plugins'
import { SettingItemBox } from '@/components/Pages/ChartItemSetting'
import { fetchDatasetOptions } from '@/api/dataset'
import { customizeHttp } from '@/api/http'
import {
  RequestBodyEnum,
  RequestContentTypeEnum,
  RequestDataTypeEnum,
  RequestHttpEnum,
  ResultEnum
} from '@/enums/httpEnum'
import {
  buildDatasetParamValues,
  buildDatasetRequestUrl,
  collectDatasetColumns,
  getMissingRequiredDatasetParams,
  normalizeDatasetParamValue,
  parseDatasetCode,
  serializeDatasetParamValues,
  type DatasetOption,
  type DatasetParamOption,
  type DatasetParamValues
} from '@/utils/dataset'
import { useTargetData } from '../../../hooks/useTargetData.hook'

const { HelpOutlineIcon, FlashIcon } = icon.ionicons5
const { targetData, chartEditStore } = useTargetData()

type NoticeType = 'info' | 'success' | 'warning' | 'error'

const selectedCode = ref<string | null>(null)
const selectedDataset = ref<DatasetOption | null>(null)
const paramValues = ref<DatasetParamValues>({})
const options = ref<DatasetOption[]>([])
const optionsLoading = ref(false)
const optionsError = ref('')
const currentKeyword = ref('')
const notice = ref('')
const noticeType = ref<NoticeType>('warning')
const noticeRetryable = ref(false)
const testLoading = ref(false)
const testError = ref('')
const testResult = ref<{ rowCount: number; columns: string[] } | null>(null)

let optionsRequestId = 0
let restoreRequestId = 0

const datasetParams = computed<DatasetParamOption[]>(() => selectedDataset.value?.params || [])

const selectOptions = computed(() => {
  const result = options.value.map(item => ({
    label: item.name || item.code,
    value: item.code
  }))
  const currentCode = selectedCode.value
  if (currentCode && !result.some(item => item.value === currentCode)) {
    result.unshift({
      label: selectedDataset.value?.name || `${currentCode}（未找到）`,
      value: currentCode
    })
  }
  return result
})

const mergeOptions = (...lists: DatasetOption[][]): DatasetOption[] => {
  const map = new Map<string, DatasetOption>()
  for (const list of lists) {
    for (const item of list) {
      if (!item?.code || map.has(item.code)) continue
      map.set(item.code, item)
    }
  }
  return Array.from(map.values())
}

const errorMessage = (error: unknown): string => {
  const candidate = error as {
    message?: string
    response?: { data?: { message?: string; msg?: string } }
  }
  return candidate?.response?.data?.message || candidate?.response?.data?.msg || candidate?.message || '请求失败'
}

const loadOptions = async (keyword: string) => {
  const requestId = ++optionsRequestId
  optionsLoading.value = true
  optionsError.value = ''
  try {
    const list = await fetchDatasetOptions(keyword)
    if (requestId !== optionsRequestId) return
    options.value = mergeOptions(list, selectedDataset.value ? [selectedDataset.value] : [])
  } catch (error) {
    if (requestId !== optionsRequestId) return
    optionsError.value = errorMessage(error)
  } finally {
    if (requestId === optionsRequestId) optionsLoading.value = false
  }
}

const searchHandle = debounce((keyword: string) => {
  currentKeyword.value = keyword
  void loadOptions(keyword)
}, 300)

const focusHandle = () => {
  if (!options.value.length && !optionsLoading.value) {
    void loadOptions(currentKeyword.value)
  }
}

const applyDataset = (dataset: DatasetOption, persist: boolean) => {
  const sameDataset = selectedCode.value === dataset.code
  const storedParams = targetData.value?.request?.requestParams?.Params as Record<string, unknown> | undefined

  selectedCode.value = dataset.code
  selectedDataset.value = dataset
  options.value = mergeOptions([dataset], options.value)
  // 回填（persist=false）始终读取已保存参数；手动切换新数据集才重置为默认值
  paramValues.value = buildDatasetParamValues(dataset, !persist || sameDataset ? storedParams : undefined)
  testError.value = ''
  testResult.value = null
  notice.value = ''
  noticeRetryable.value = false

  if (!persist) return
  const request = targetData.value?.request
  if (!request) return
  request.requestDataType = RequestDataTypeEnum.DATASET
  request.requestHttpType = RequestHttpEnum.GET
  request.requestContentType = RequestContentTypeEnum.DEFAULT
  request.requestParamsBodyType = RequestBodyEnum.NONE
  request.requestUrl = buildDatasetRequestUrl(dataset.code)
  request.requestParams.Params = serializeDatasetParamValues(dataset, paramValues.value)
}

const restoreDataset = async (code: string) => {
  const requestId = ++restoreRequestId
  notice.value = ''
  noticeRetryable.value = false
  try {
    let list = await fetchDatasetOptions(code)
    if (requestId !== restoreRequestId) return
    let matched = list.find(item => item.code === code)
    if (!matched) {
      // keyword 可能只匹配名称，回退到完整列表再按 code 精确查找一次
      const all = await fetchDatasetOptions('')
      if (requestId !== restoreRequestId) return
      list = mergeOptions(list, all)
      matched = all.find(item => item.code === code)
    }
    options.value = mergeOptions(list, selectedDataset.value ? [selectedDataset.value] : [])

    if (!matched) {
      selectedCode.value = code
      selectedDataset.value = null
      paramValues.value = {}
      noticeType.value = 'warning'
      notice.value = `未找到数据集「${code}」，可能已被删除或无权访问。已保留原请求配置，可重新选择数据集覆盖。`
      return
    }

    applyDataset(matched, false)
  } catch (error) {
    if (requestId !== restoreRequestId) return
    selectedCode.value = code
    selectedDataset.value = null
    paramValues.value = {}
    noticeType.value = 'error'
    notice.value = `读取数据集「${code}」失败：${errorMessage(error)}`
    noticeRetryable.value = true
  }
}

const retryRestore = () => {
  if (selectedCode.value) {
    void restoreDataset(selectedCode.value)
  } else {
    void loadOptions(currentKeyword.value)
  }
}

const selectHandle = (code: string) => {
  const dataset = options.value.find(item => item.code === code)
  if (!dataset) {
    window['$message'].warning(`数据集「${code}」不在当前列表中，请重新搜索`)
    return
  }
  // 取消可能仍在途的旧回填请求，避免覆盖用户刚选的数据集
  restoreRequestId++
  applyDataset(dataset, true)
}

const inputKind = (param: DatasetParamOption): 'text' | 'number' | 'date' | 'boolean' => {
  const type = (param.type || 'text').toLowerCase()
  if (type === 'number') return 'number'
  if (type === 'date') return 'date'
  if (type === 'boolean') return 'boolean'
  return 'text'
}

const asText = (value: unknown): string => (value === null || value === undefined ? '' : String(value))

const asNumber = (value: unknown): number | null => {
  if (value === null || value === undefined || value === '') return null
  const numberValue = Number(value)
  return Number.isFinite(numberValue) ? numberValue : null
}

const asDate = (value: unknown): string => (value === null || value === undefined ? '' : String(value))

const asBoolean = (value: unknown): boolean => {
  if (typeof value === 'boolean') return value
  return value === 'true' || value === 1 || value === '1'
}

const writeParams = () => {
  const dataset = selectedDataset.value
  const request = targetData.value?.request
  if (!dataset || !request) return
  request.requestParams.Params = serializeDatasetParamValues(dataset, paramValues.value)
}

const setParam = (name: string, value: unknown) => {
  const param = datasetParams.value.find(item => item.name === name)
  paramValues.value = {
    ...paramValues.value,
    [name]: param ? normalizeDatasetParamValue(param, value) : value
  }
  writeParams()
}

const sendHandle = async () => {
  const dataset = selectedDataset.value
  const request = targetData.value?.request
  if (!dataset || !request) {
    window['$message'].warning('请先选择数据集')
    return
  }

  const missing = getMissingRequiredDatasetParams(dataset, paramValues.value)
  if (missing.length) {
    window['$message'].warning(`请填写必填参数：${missing.join('、')}`)
    return
  }

  writeParams()
  testLoading.value = true
  testError.value = ''
  testResult.value = null
  try {
    const res = await customizeHttp(toRaw(request), toRaw(chartEditStore.getRequestGlobalConfig))
    if (!res) {
      throw new Error('请求未发出，请检查数据集地址或登录状态')
    }
    if (res.code !== undefined && res.code !== ResultEnum.SUCCESS) {
      testError.value = (res as any).message || (res as any).msg || `请求失败（code=${res.code}）`
      console.error('[goview][dataset] 数据集请求失败', res)
      return
    }
    if (!Array.isArray(res.data)) {
      throw new Error('数据集接口返回的 data 不是数组')
    }
    const target = targetData.value
    if (!target?.option) {
      throw new Error('当前组件没有 dataset 容器，无法写入数据集结果')
    }
    target.option.dataset = res.data
    testResult.value = {
      rowCount: res.data.length,
      columns: collectDatasetColumns(res.data)
    }
    window['$message'].success(`请求成功：返回 ${res.data.length} 行`)
  } catch (error) {
    testError.value = errorMessage(error)
    window['$message'].error(testError.value)
    console.error('[goview][dataset] 测试请求失败', error)
  } finally {
    testLoading.value = false
  }
}

watch(
  () => [targetData.value?.request?.requestDataType, targetData.value?.request?.requestUrl] as const,
  ([requestDataType, requestUrl]) => {
    if (requestDataType !== RequestDataTypeEnum.DATASET) return
    const code = parseDatasetCode(requestUrl)
    if (!code) {
      selectedCode.value = null
      selectedDataset.value = null
      paramValues.value = {}
      testError.value = ''
      testResult.value = null
      return
    }
    if (selectedCode.value === code && selectedDataset.value) return
    if (selectedCode.value === code && notice.value) return
    void restoreDataset(code)
  },
  { immediate: true }
)

onBeforeUnmount(() => {
  searchHandle.cancel()
})
</script>

<style lang="scss" scoped>
@include go('chart-configurations-data-dataset') {
  .dataset-meta {
    margin-top: 6px;
  }
  .dataset-notice {
    margin-top: 8px;
  }
  .dataset-params {
    display: flex;
    flex-direction: column;
    gap: 8px;
    width: 100%;
  }
  .dataset-param {
    display: flex;
    align-items: center;
    gap: 10px;
  }
  .dataset-param-label {
    display: flex;
    align-items: center;
    gap: 4px;
    width: 110px;
    flex-shrink: 0;
    overflow: hidden;
  }
  .dataset-param-label .n-text {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .dataset-result {
    margin-top: 10px;
  }
}
</style>
