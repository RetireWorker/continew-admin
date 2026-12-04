import { beforeEach, describe, expect, it, vi } from 'vitest'

const httpMock = vi.hoisted(() => ({ post: vi.fn() }))
vi.mock('@/lib/http', () => ({ http: httpMock }))

import { runGoviewTestConnection, testGoviewDatasource } from '@/lib/api/goview'
import type { GoviewDatasourceTestReq } from '@/lib/api/goview'

const body: GoviewDatasourceTestReq = {
  name: '业务库',
  code: 'biz',
  dbType: 'MYSQL',
  jdbcUrl: 'jdbc:mysql://10.0.0.12:3306/biz',
  username: 'reader',
  poolSize: 5,
  queryTimeout: 30,
  status: 1,
  remarks: null,
  datasourceId: 7
}

function hooks() {
  return { onSuccess: vi.fn(), onFailure: vi.fn() }
}

describe('test connection failure contract', () => {
  beforeEach(() => {
    httpMock.post.mockReset()
  })

  it('posts to the test endpoint with the form body', async () => {
    httpMock.post.mockResolvedValue({ success: true, message: '连接成功' })

    await testGoviewDatasource(body)

    expect(httpMock.post).toHaveBeenCalledWith('/goview/admin/datasources/test', body)
  })

  it('takes the failure branch on {success:false,message} and never marks the config as tested', async () => {
    httpMock.post.mockResolvedValue({ success: false, message: '密码错误，鉴权失败' })
    const sink = hooks()

    const outcome = await runGoviewTestConnection(body, sink)

    expect(outcome).toEqual({ tested: false })
    expect(sink.onFailure).toHaveBeenCalledWith('密码错误，鉴权失败')
    expect(sink.onSuccess).not.toHaveBeenCalled()
  })

  it('takes the success branch only when success is exactly true', async () => {
    httpMock.post.mockResolvedValue({ success: true, message: '连接成功' })
    const sink = hooks()

    const outcome = await runGoviewTestConnection(body, sink)

    expect(outcome).toEqual({ tested: true })
    expect(sink.onSuccess).toHaveBeenCalledOnce()
    expect(sink.onFailure).not.toHaveBeenCalled()
  })

  it('falls back to a generic failure message when the backend omits it', async () => {
    httpMock.post.mockResolvedValue(null)
    const sink = hooks()

    expect(await runGoviewTestConnection(body, sink)).toEqual({ tested: false })
    expect(sink.onFailure).toHaveBeenCalledWith('连接失败，请检查连接配置')
    expect(sink.onSuccess).not.toHaveBeenCalled()
  })
})
