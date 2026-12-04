import * as React from 'react'

import { Play, Table2 } from 'lucide-react'

import { QueryState } from '@/components/query-state'
import { Button } from '@/components/ui/button'
import { Empty, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty'
import { FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import {
  previewGoviewDataset,
  type GoviewDatasetParam,
  type GoviewDatasetPreviewResp,
  type GoviewDatasetRow
} from '@/lib/api/goview'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import { ApiError } from '@/lib/http'

const PLACEHOLDERS: Record<GoviewDatasetParam['type'], string> = {
  STRING: '文本值',
  NUMBER: '数值',
  BOOLEAN: 'true / false',
  DATE: 'yyyy-MM-dd'
}

/** Cell text for any JSON value the driver returns; objects fall back to their JSON form. */
export function formatPreviewCell(value: unknown): string {
  if (value === null || value === undefined || value === '') {
    return EMPTY_PLACEHOLDER
  }

  if (typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean') {
    return String(value)
  }

  try {
    return JSON.stringify(value) ?? String(value)
  } catch {
    return String(value)
  }
}

/**
 * Coerces one preview input to the declared parameter type.
 *
 * An empty value is `null` so the server sees "not provided" rather than an empty string; a number or
 * boolean that does not parse keeps the raw text and lets the backend report the type error.
 */
export function toPreviewParamValue(raw: string, type: GoviewDatasetParam['type']): string | number | boolean | null {
  const text = raw.trim()

  if (!text) {
    return null
  }

  if (type === 'NUMBER') {
    const numeric = Number(text)
    return Number.isFinite(numeric) ? numeric : text
  }

  if (type === 'BOOLEAN') {
    const lowered = text.toLowerCase()
    if (lowered === 'true' || lowered === '1') {
      return true
    }
    if (lowered === 'false' || lowered === '0') {
      return false
    }
  }

  return text
}

/** Local pre-flight: a required parameter with no value and no default would fail on the server. */
export function missingPreviewParams(params: readonly GoviewDatasetParam[], values: Record<string, string>): string[] {
  return params
    .filter(param => param.required)
    .filter(param => !values[param.name]?.trim() && !String(param.defaultValue ?? '').trim())
    .map(param => param.name)
}

interface DatasetPreviewPanelProps {
  /** The saved dataset to run, or `null` while the record has no id yet (an unsaved create). */
  readonly datasetId: string | number | null
  readonly params: readonly GoviewDatasetParam[]
  /** Seeds each input once its declared name appears; the user's edits win over later defaults. */
  readonly className?: string
}

/**
 * Runs `POST /datasets/{id}/preview` and renders the returned header and rows.
 *
 * Preview only exists for a saved dataset because the endpoint takes an id and executes the stored SQL
 * rather than the text on screen; an unsaved create therefore explains why it cannot preview.
 * A failing run shows the backend message in place, and a message that is only the generic HTTP text
 * is widened into an actionable hint so the panel never sits on a bare exception.
 */
export function DatasetPreviewPanel({ datasetId, params, className }: DatasetPreviewPanelProps) {
  const [values, setValues] = React.useState<Record<string, string>>({})
  const [result, setResult] = React.useState<GoviewDatasetPreviewResp | null>(null)
  const [isRunning, setIsRunning] = React.useState(false)
  const [error, setError] = React.useState<string | null>(null)

  // Defaults seed the inputs so a run needs no typing when every required parameter has one. The
  // guard returns the same object when nothing is missing, so an unstable `params` identity from the
  // parent cannot turn this into a render loop, and a value the user cleared is not re-seeded.
  React.useEffect(() => {
    setValues(current => {
      const missing = params.filter(param => current[param.name] === undefined && param.defaultValue)
      if (missing.length === 0) {
        return current
      }

      const next = { ...current }
      for (const param of missing) {
        next[param.name] = String(param.defaultValue)
      }
      return next
    })
  }, [params])

  const run = async () => {
    if (datasetId === null) {
      return
    }

    const missing = missingPreviewParams(params, values)
    if (missing.length > 0) {
      setError(`请先填写必填参数：${missing.join('、')}`)
      return
    }

    const body: Record<string, string | number | boolean | null> = {}
    for (const param of params) {
      const raw = values[param.name] ?? ''
      const value = toPreviewParamValue(raw, param.type)
      // A parameter left blank with no default is omitted so the server applies its own rule.
      if (value !== null) {
        body[param.name] = value
      }
    }

    setIsRunning(true)
    setError(null)

    try {
      setResult(await previewGoviewDataset(datasetId, body))
    } catch (caught) {
      setResult(null)
      setError(describeFailure(caught))
    } finally {
      setIsRunning(false)
    }
  }

  if (datasetId === null) {
    return (
      <Empty className={className}>
        <EmptyHeader>
          <EmptyMedia variant="icon">
            <Table2 />
          </EmptyMedia>
          <EmptyTitle>保存后可预览</EmptyTitle>
          <EmptyDescription>预览执行的是已保存的 SQL，新建的数据集需先保存</EmptyDescription>
        </EmptyHeader>
      </Empty>
    )
  }

  const columns = result?.columns ?? []
  const rows = result?.rows ?? []

  return (
    <div className={className}>
      <div className="flex flex-col gap-3">
        {params.length > 0 ? (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {params.map(param => (
              <div key={param.name} className="flex flex-col gap-1.5">
                <FieldLabel htmlFor={`preview-${param.name}`}>
                  {param.name}
                  {param.required ? <span className="text-destructive">*</span> : null}
                </FieldLabel>
                <Input
                  id={`preview-${param.name}`}
                  value={values[param.name] ?? ''}
                  placeholder={param.defaultValue ? String(param.defaultValue) : PLACEHOLDERS[param.type]}
                  disabled={isRunning}
                  className={param.type === 'DATE' ? 'font-mono text-xs' : undefined}
                  onChange={event => setValues(current => ({ ...current, [param.name]: event.target.value }))}
                />
              </div>
            ))}
          </div>
        ) : (
          <p className="text-xs text-muted-foreground">该数据集未声明参数，可直接预览。</p>
        )}

        <div className="flex items-center gap-2">
          <Button type="button" variant="outline" size="sm" disabled={isRunning} onClick={() => void run()}>
            {isRunning ? <Spinner /> : <Play />}
            {isRunning ? '预览中' : '预览'}
          </Button>
          {result ? (
            <span className="text-xs text-muted-foreground tabular-nums">
              返回 {rows.length} 行 · {columns.length} 列
            </span>
          ) : null}
        </div>

        {error ? (
          <p
            role="alert"
            className="rounded-lg border border-destructive/30 bg-destructive/5 px-3 py-2 text-xs text-destructive"
          >
            {error}
          </p>
        ) : null}

        {result ? <PreviewResultTable columns={columns} rows={rows} /> : null}
      </div>
    </div>
  )
}

/** Turns a failure into one readable line, keeping the backend's own wording whenever it has one. */
function describeFailure(caught: unknown): string {
  if (caught instanceof ApiError) {
    const message = caught.message?.trim()

    if (message && !/^请求(错误|出错|失败)/.test(message) && !/服务器错误|网络/.test(message)) {
      return message
    }

    return `预览失败：${message || '数据查询未成功'}。请确认数据源可用、SQL 为只读查询且参数类型正确`
  }

  if (caught instanceof Error && caught.message) {
    return `预览失败：${caught.message}`
  }

  return '预览失败，请检查 SQL 与参数后重试'
}

function PreviewResultTable({
  columns,
  rows
}: {
  columns: GoviewDatasetPreviewResp['columns']
  rows: GoviewDatasetRow[]
}) {
  const heads = columns && columns.length > 0 ? columns : inferColumns(rows)

  if (heads.length === 0) {
    return <QueryState state="empty" title="查询未返回列" />
  }

  return (
    <div className="max-h-80 overflow-auto rounded-lg border">
      <Table scrollArea>
        <TableHeader>
          <TableRow>
            {heads.map(column => (
              <TableHead key={column.name} className="font-mono text-xs whitespace-nowrap">
                {column.name}
                {column.type ? <span className="ms-1 text-muted-foreground">{column.type}</span> : null}
              </TableHead>
            ))}
          </TableRow>
        </TableHeader>
        <TableBody>
          {rows.length === 0 ? (
            <TableRow>
              <TableCell colSpan={heads.length}>
                <span className="text-muted-foreground">查询成功，但没有匹配的数据</span>
              </TableCell>
            </TableRow>
          ) : (
            rows.map((row, index) => (
              <TableRow key={index}>
                {heads.map(column => (
                  <TableCell key={column.name} className="font-mono text-xs">
                    {formatPreviewCell(row[column.name])}
                  </TableCell>
                ))}
              </TableRow>
            ))
          )}
        </TableBody>
      </Table>
    </div>
  )
}

/** Fallback header when the backend returns rows without `columns` (an older build). */
function inferColumns(rows: readonly GoviewDatasetRow[]) {
  const names: string[] = []

  for (const row of rows) {
    for (const key of Object.keys(row)) {
      if (!names.includes(key)) {
        names.push(key)
      }
    }
  }

  return names.map(name => ({ name, type: null }))
}
