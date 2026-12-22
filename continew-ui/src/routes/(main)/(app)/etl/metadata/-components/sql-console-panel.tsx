import * as React from 'react'

import { CirclePlay, Search } from 'lucide-react'

import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'
import { Empty, EmptyHeader, EmptyTitle } from '@/components/ui/empty'
import { Spinner } from '@/components/ui/spinner'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { executeSql, executeSqlQuery, type SqlQueryResult } from '@/lib/api/etl'
import { isDdlStatement } from '@/lib/etl/sql'

const RESULT_PAGE_SIZE = 50

interface SqlConsolePanelProps {
  readonly datasourceId: number | undefined
  readonly sqlText: string
  readonly onSqlTextChange: (value: string) => void
  readonly canQuery: boolean
  readonly canExecute: boolean
  /** Changing this clears the previous result, e.g. when the datasource or table changes. */
  readonly resetKey: string
}

interface SqlExecutionState {
  readonly result: SqlQueryResult | null
  readonly messages: string[]
  readonly errorMessage: string
  readonly executeTime: number | null
  readonly affectedRows: number | null
}

const EMPTY_STATE: SqlExecutionState = {
  result: null,
  messages: [],
  errorMessage: '',
  executeTime: null,
  affectedRows: null
}

/**
 * The「SQL 查询」页签: a plain monospace textarea plus a SELECT/DML result panel.
 *
 * The source embedded a CodeMirror editor; here the design system has no code editor, so a
 * textarea keeps the same actions (execute query / execute DML-DDL, Ctrl/Cmd+Enter) without
 * pulling in a second editor dependency. DDL runs behind an explicit confirmation.
 */
export function SqlConsolePanel({
  datasourceId,
  sqlText,
  onSqlTextChange,
  canQuery,
  canExecute,
  resetKey
}: SqlConsolePanelProps) {
  const [state, setState] = React.useState<SqlExecutionState>(EMPTY_STATE)
  const [page, setPage] = React.useState(1)
  const [queryPending, setQueryPending] = React.useState(false)
  const [executePending, setExecutePending] = React.useState(false)
  const [confirmDdlOpen, setConfirmDdlOpen] = React.useState(false)

  React.useEffect(() => {
    setState(EMPTY_STATE)
    setPage(1)
  }, [resetKey])

  const clearResult = () => {
    setState(EMPTY_STATE)
    setPage(1)
  }

  const runQuery = async () => {
    if (!datasourceId) {
      toast.add({ title: '请先选择数据源', type: 'warning' })
      return
    }
    if (!sqlText.trim()) {
      toast.add({ title: '请输入 SQL 语句', type: 'warning' })
      return
    }
    clearResult()
    setQueryPending(true)
    const start = Date.now()
    try {
      const data = await executeSqlQuery(datasourceId, sqlText)
      setState(prev => ({
        ...prev,
        result: data,
        affectedRows: data.affectedRows,
        executeTime: Date.now() - start
      }))
      toast.add({ title: `查询完成，共 ${data.affectedRows} 行`, type: 'success' })
    } catch (error) {
      setState(prev => ({
        ...prev,
        errorMessage: error instanceof Error ? error.message : '查询失败',
        executeTime: Date.now() - start
      }))
    } finally {
      setQueryPending(false)
    }
  }

  const runDml = async () => {
    if (!datasourceId) {
      toast.add({ title: '请先选择数据源', type: 'warning' })
      return
    }
    clearResult()
    setExecutePending(true)
    const start = Date.now()
    try {
      const data = await executeSql(datasourceId, sqlText)
      setState(prev => ({
        ...prev,
        messages: data.messages ?? [],
        affectedRows: data.affectedRows,
        executeTime: Date.now() - start
      }))
      toast.add({ title: `执行完成，影响 ${data.affectedRows} 行`, type: 'success' })
    } catch (error) {
      setState(prev => ({
        ...prev,
        errorMessage: error instanceof Error ? error.message : '执行失败',
        executeTime: Date.now() - start
      }))
    } finally {
      setExecutePending(false)
    }
  }

  const requestExecuteDml = () => {
    if (!datasourceId) {
      toast.add({ title: '请先选择数据源', type: 'warning' })
      return
    }
    if (!sqlText.trim()) {
      toast.add({ title: '请输入 SQL 语句', type: 'warning' })
      return
    }
    if (isDdlStatement(sqlText)) {
      setConfirmDdlOpen(true)
      return
    }
    void runDml()
  }

  const hasOutput = state.result !== null || state.messages.length > 0 || state.errorMessage !== ''
  const totalPages =
    state.result && state.result.rows.length > RESULT_PAGE_SIZE
      ? Math.ceil(state.result.rows.length / RESULT_PAGE_SIZE)
      : 1
  const visibleRows = state.result
    ? state.result.rows.slice((page - 1) * RESULT_PAGE_SIZE, page * RESULT_PAGE_SIZE)
    : []

  return (
    <div className="flex min-h-0 flex-1 flex-col gap-3">
      <div className="shrink-0">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-1.5">
            {canQuery ? (
              <Button
                type="button"
                size="sm"
                disabled={!sqlText.trim() || queryPending}
                onClick={() => void runQuery()}
              >
                {queryPending ? <Spinner /> : <Search />}
                执行查询
              </Button>
            ) : null}
            {canExecute ? (
              <Button
                type="button"
                size="sm"
                variant="secondary"
                disabled={!sqlText.trim() || executePending}
                onClick={requestExecuteDml}
              >
                {executePending ? <Spinner /> : <CirclePlay />}
                执行 DML/DDL
              </Button>
            ) : null}
          </div>
          <span className="text-xs text-muted-foreground">Ctrl/⌘ + Enter 执行查询</span>
        </div>
        <Textarea
          value={sqlText}
          onChange={event => onSqlTextChange(event.target.value)}
          onKeyDown={event => {
            if ((event.ctrlKey || event.metaKey) && event.key === 'Enter') {
              event.preventDefault()
              void runQuery()
            }
          }}
          placeholder="输入 SQL 语句，例如 SELECT * FROM 表名"
          spellCheck={false}
          className="mt-2 min-h-40 resize-y font-mono text-xs"
        />
      </div>

      <div className="flex min-h-0 flex-1 flex-col rounded-lg border">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b px-3 py-2">
          <div className="flex items-center gap-2 text-xs">
            <span className="text-sm font-medium">执行结果</span>
            {state.executeTime !== null ? (
              <span className="text-muted-foreground">耗时 {state.executeTime}ms</span>
            ) : null}
            {state.affectedRows !== null ? (
              <span className="text-muted-foreground">{state.affectedRows} 行</span>
            ) : null}
          </div>
          {hasOutput ? (
            <Button type="button" size="xs" variant="ghost" onClick={clearResult}>
              清空结果
            </Button>
          ) : null}
        </div>

        <div className="flex min-h-0 flex-1 flex-col overflow-auto p-3">
          {state.result && state.result.rows.length > 0 ? (
            <>
              <div className="min-h-0 flex-1 overflow-auto">
                <Table>
                  <TableHeader>
                    <TableRow>
                      {state.result.columns.map(column => (
                        <TableHead key={column} className="whitespace-nowrap">
                          {column}
                        </TableHead>
                      ))}
                    </TableRow>
                  </TableHeader>
                  <TableBody>
                    {visibleRows.map((row, rowIndex) => (
                      <TableRow key={rowIndex}>
                        {state.result?.columns.map(column => (
                          <TableCell key={column} className="max-w-60 truncate">
                            {formatCell(row[column])}
                          </TableCell>
                        ))}
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </div>
              {totalPages > 1 ? (
                <div className="flex shrink-0 items-center justify-between pt-2 text-xs text-muted-foreground">
                  <span>
                    第 {page} / {totalPages} 页，共 {state.result.rows.length} 行
                  </span>
                  <div className="flex items-center gap-1">
                    <Button
                      type="button"
                      size="xs"
                      variant="outline"
                      disabled={page <= 1}
                      onClick={() => setPage(current => Math.max(1, current - 1))}
                    >
                      上一页
                    </Button>
                    <Button
                      type="button"
                      size="xs"
                      variant="outline"
                      disabled={page >= totalPages}
                      onClick={() => setPage(current => Math.min(totalPages, current + 1))}
                    >
                      下一页
                    </Button>
                  </div>
                </div>
              ) : null}
            </>
          ) : state.messages.length > 0 ? (
            <div className="flex flex-col gap-1">
              {state.messages.map((message, index) => (
                <p
                  key={index}
                  className="rounded-md bg-emerald-500/10 px-3 py-1.5 text-xs text-emerald-700 dark:text-emerald-400"
                >
                  {message}
                </p>
              ))}
            </div>
          ) : null}

          {state.errorMessage ? (
            <p className="rounded-md bg-destructive/10 px-3 py-1.5 text-xs text-destructive">{state.errorMessage}</p>
          ) : null}

          {!hasOutput ? (
            <Empty className="gap-2 p-4">
              <EmptyHeader>
                <EmptyTitle>点击左侧表名可生成默认查询语句</EmptyTitle>
              </EmptyHeader>
            </Empty>
          ) : null}
        </div>
      </div>

      <AlertDialog open={confirmDdlOpen} onOpenChange={setConfirmDdlOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>DDL 操作安全提示</AlertDialogTitle>
            <AlertDialogDescription>
              检测到 DDL 操作（CREATE/ALTER/DROP），可能修改表结构或删除数据，确认要执行吗？
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={executePending}>取消</AlertDialogCancel>
            <AlertDialogAction
              disabled={executePending}
              onClick={() => {
                setConfirmDdlOpen(false)
                void runDml()
              }}
            >
              确认执行
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}

function formatCell(value: unknown): string {
  if (value === null || value === undefined) {
    return 'NULL'
  }
  if (value instanceof Date) {
    return value.toISOString()
  }
  if (typeof value === 'object') {
    return JSON.stringify(value)
  }
  return String(value)
}
