import { get } from '@/api/http'
import { ResultEnum } from '@/enums/httpEnum'
import type { DatasetOption } from '@/utils/dataset'

interface DatasetOptionsResponse {
  code?: number
  data?: DatasetOption[]
  message?: string
  msg?: string
}

/**
 * 远程搜索数据集（design 作用域）。
 * 实际请求地址由 axios baseURL 补全为 /api/goview/runtime/dataset/options?keyword=
 */
export const fetchDatasetOptions = async (keyword = ''): Promise<DatasetOption[]> => {
  const res = await get<DatasetOption[]>('/dataset/options', { keyword })
  const payload = res as unknown as DatasetOptionsResponse
  if (payload.code !== ResultEnum.SUCCESS) {
    throw new Error(payload.message || payload.msg || '获取数据集列表失败')
  }
  return Array.isArray(payload.data) ? payload.data : []
}
