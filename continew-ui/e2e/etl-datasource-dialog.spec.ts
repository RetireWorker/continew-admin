import { expect, test, type Page } from '@playwright/test'

import { AUTH_STATE_FILE } from './helpers'

const VIEWPORTS = [
  { width: 1440, height: 900 },
  { width: 1280, height: 720 },
  { width: 800, height: 600 }
]

interface Measurement {
  viewportHeight: number
  dialog: { top: number; bottom: number; height: number }
  firstInput: { top: number; bottom: number } | null
  buttons: { name: string; top: number; bottom: number; height: number }[]
  scrollContainer: { scrollHeight: number; clientHeight: number } | null
}

interface DatasourceFixture {
  id: string
  name: string
  code: string
  dbType: 'mysql'
  host: string
  port: number
  databaseName: string
  jdbcUrl: string
  username: string
  driverClassName: string
  status: 1
  createTime: string
}

/** 编辑态只读 fixture：不含密码等真实凭据，字段对齐 EtlDataSourceResp。 */
const DATASOURCE_FIXTURE: DatasourceFixture = {
  id: '926036551526252558',
  name: 'E2E 演示数据源',
  code: 'e2e_demo',
  dbType: 'mysql',
  host: 'localhost',
  port: 3306,
  databaseName: 'continew_admin',
  jdbcUrl:
    'jdbc:mysql://localhost:3306/continew_admin?useUnicode=true&characterEncoding=UTF-8&useSSL=false&allowPublicKeyRetrieval=true',
  username: 'e2e_reader',
  driverClassName: 'com.mysql.cj.jdbc.Driver',
  status: 1,
  createTime: '2026-01-01 00:00:00'
}

const DATASOURCE_LIST_PATH = '/api/etl/datasource'
const DATASOURCE_DETAIL_PATH = `${DATASOURCE_LIST_PATH}/${DATASOURCE_FIXTURE.id}`

function envelope(data: unknown) {
  return { success: true, code: '0', msg: 'ok', data }
}

/**
 * 拦截数据源列表与详情，让编辑态用例不依赖数据库里已有数据源：
 * 列表只匹配 pathname 精确等于 /api/etl/datasource（不误拦详情或子路径）。
 */
async function mockDatasources(page: Page) {
  await page.route(
    url => url.pathname === DATASOURCE_LIST_PATH || url.pathname === DATASOURCE_DETAIL_PATH,
    async route => {
      const { pathname } = new URL(route.request().url())
      if (route.request().method() !== 'GET') return route.fallback()
      if (pathname === DATASOURCE_LIST_PATH) {
        return route.fulfill({ json: envelope({ list: [DATASOURCE_FIXTURE], total: 1 }) })
      }
      if (pathname === DATASOURCE_DETAIL_PATH) {
        return route.fulfill({ json: envelope(DATASOURCE_FIXTURE) })
      }
      return route.fallback()
    }
  )
}

/** 量取当前弹窗及其操作按钮相对视口的位置，滚动容器按可滚动溢出判定。 */
async function measureDialog(page: Page): Promise<Measurement> {
  return page.evaluate(() => {
    const dialog = document.querySelector('[role="dialog"]')
    if (!dialog) throw new Error('弹窗未渲染')
    const rect = (element: Element) => {
      const box = element.getBoundingClientRect()
      return { top: box.top, bottom: box.bottom, height: box.height }
    }
    const buttons = [...dialog.querySelectorAll('button')].map(button => ({
      name: (button.textContent ?? '').trim(),
      ...rect(button)
    }))
    const scrollContainer = [...dialog.querySelectorAll('*')].find(element => {
      const style = getComputedStyle(element)
      return /auto|scroll/.test(style.overflowY) && element.scrollHeight > element.clientHeight
    })
    const firstInput = dialog.querySelector('input')
    return {
      viewportHeight: window.innerHeight,
      dialog: rect(dialog),
      firstInput: firstInput ? rect(firstInput) : null,
      buttons,
      scrollContainer: scrollContainer
        ? {
            scrollHeight: scrollContainer.scrollHeight,
            clientHeight: scrollContainer.clientHeight
          }
        : null
    }
  })
}

function expectDialogFits(measurement: Measurement, primaryButton: string) {
  expect(measurement.dialog.top).toBeGreaterThanOrEqual(0)
  expect(measurement.dialog.bottom).toBeLessThanOrEqual(measurement.viewportHeight)
  expect(measurement.firstInput).not.toBeNull()
  expect(measurement.firstInput!.top).toBeGreaterThanOrEqual(0)
  expect(measurement.firstInput!.bottom).toBeLessThanOrEqual(measurement.dialog.bottom)
  for (const name of ['取消', primaryButton]) {
    const button = measurement.buttons.find(item => item.name === name)
    expect(button, `缺少按钮 ${name}`).toBeDefined()
    expect(button!.height).toBeGreaterThan(0)
    expect(button!.top).toBeGreaterThanOrEqual(0)
    expect(button!.bottom).toBeLessThanOrEqual(measurement.viewportHeight)
  }
  expect(measurement.scrollContainer).not.toBeNull()
  expect(measurement.scrollContainer!.scrollHeight).toBeGreaterThan(measurement.scrollContainer!.clientHeight)
}

async function openDialog(page: Page, viewport: { width: number; height: number }, trigger: string | RegExp) {
  await page.setViewportSize(viewport)
  await page.goto('/etl/datasource')
  await page.getByRole('button', { name: trigger }).first().click()
  await expect(page.getByRole('dialog')).toBeVisible()
}

test.describe('ETL 数据源弹窗', () => {
  test.use({ storageState: AUTH_STATE_FILE })

  for (const viewport of VIEWPORTS) {
    test(`新增数据源弹窗在 ${viewport.width}x${viewport.height} 下完整落入视口`, async ({ page }) => {
      await openDialog(page, viewport, '新增数据源')
      const dialog = page.getByRole('dialog')
      await expect(dialog.getByRole('heading', { name: '新增数据源' })).toBeVisible()
      await expect(dialog.getByRole('button', { name: '取消' })).toBeVisible()
      await expect(dialog.getByRole('button', { name: '新增', exact: true })).toBeVisible()
      await expect.poll(async () => (await measureDialog(page)).dialog.height).toBeGreaterThan(0)
      expectDialogFits(await measureDialog(page), '新增')
      await page.keyboard.press('Escape')
      await expect(dialog).toBeHidden()
    })

    test(`修改数据源弹窗在 ${viewport.width}x${viewport.height} 下完整落入视口`, async ({ page }) => {
      await mockDatasources(page)
      await openDialog(page, viewport, /修改/)
      const dialog = page.getByRole('dialog')
      await expect(dialog.getByRole('heading', { name: '修改数据源' })).toBeVisible()
      await expect(dialog.getByRole('button', { name: '取消' })).toBeVisible()
      await expect(dialog.getByRole('button', { name: '保存', exact: true })).toBeVisible()
      await expect.poll(async () => (await measureDialog(page)).dialog.height).toBeGreaterThan(0)
      expectDialogFits(await measureDialog(page), '保存')
      await page.keyboard.press('Escape')
      await expect(dialog).toBeHidden()
    })
  }
})
