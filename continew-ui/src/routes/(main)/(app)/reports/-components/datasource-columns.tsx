import type { ColumnDef } from '@tanstack/react-table'
import { Database, Pen, PlugZap, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { Spinner } from '@/components/ui/spinner'
import { GOVIEW_DB_TYPE_LABELS, type GoviewDatasourceResp } from '@/lib/api/goview'
import type { DataTableFeatures } from '@/lib/data-table-features'

/** The row actions the table raises; the screen decides which of them the user may trigger. */
export type DatasourceAction = 'edit' | 'test' | 'delete'

interface DatasourceColumnOptions {
  /** Index of the first row on the current page, so 序号 stays continuous across pages. */
  readonly rowOffset: number
  readonly canUpdate: boolean
  readonly canTest: boolean
  readonly canDelete: boolean
  /** One connection test at a time: it opens a real socket and takes up to 5s. */
  readonly testingId: string | number | null
  readonly onAction: (action: DatasourceAction, datasource: GoviewDatasourceResp) => void
}

type RowActionsProps = Omit<DatasourceColumnOptions, 'rowOffset' | 'testingId'> & {
  readonly datasource: GoviewDatasourceResp
  readonly isTesting: boolean
}

function RowActions({ datasource, canUpdate, canTest, canDelete, isTesting, onAction }: RowActionsProps) {
  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu
        showMenu={canDelete}
        primary={
          <>
            {canTest ? (
              <Button
                variant="ghost"
                size="icon-sm"
                aria-label="测试连接"
                title={isTesting ? '测试中' : '测试连接'}
                disabled={isTesting}
                onClick={() => onAction('test', datasource)}
              >
                {isTesting ? <Spinner /> : <PlugZap />}
              </Button>
            ) : null}
            {canUpdate ? (
              <Button
                variant="ghost"
                size="icon-sm"
                aria-label="修改数据源"
                title="修改数据源"
                onClick={() => onAction('edit', datasource)}
              >
                <Pen />
              </Button>
            ) : null}
          </>
        }
      >
        {canDelete ? (
          <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', datasource)}>
            <Trash2 />
            删除
          </DropdownMenuItem>
        ) : null}
      </RowActionsMenu>
    </div>
  )
}

/** Builds the datasource table columns: 序号/名称/编码/库型/地址/状态/创建时间/操作. */
export function createDatasourceColumns({ rowOffset, onAction, ...permissions }: DatasourceColumnOptions) {
  const columns: ColumnDef<DataTableFeatures, GoviewDatasourceResp>[] = [
    {
      id: 'index',
      header: '序号',
      enableHiding: false,
      cell: ({ row }) => <div className="tabular-nums">{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'name',
      header: '名称',
      cell: ({ row }) => (
        <div className="flex min-w-0 items-center gap-1.5">
          <Database className="size-3.5 shrink-0 text-muted-foreground" />
          <TextCell value={row.original.name} maxWidth="max-w-40" className="font-medium" />
        </div>
      )
    },
    {
      accessorKey: 'code',
      header: '编码',
      cell: ({ row }) => <TextCell value={row.original.code} maxWidth="max-w-40" className="font-mono text-xs" />
    },
    {
      accessorKey: 'dbType',
      header: '库型',
      cell: ({ row }) => <TextCell value={GOVIEW_DB_TYPE_LABELS[row.original.dbType] ?? row.original.dbType} />,
      enableHiding: true
    },
    {
      accessorKey: 'jdbcUrl',
      header: '地址',
      cell: ({ row }) => <TextCell value={row.original.jdbcUrl} maxWidth="max-w-72" className="font-mono text-xs" />
    },
    {
      id: 'status',
      header: '状态',
      cell: ({ row }) => <StatusCell status={row.original.status} />
    },
    {
      accessorKey: 'createTime',
      header: '创建时间',
      cell: ({ row }) => <TextCell value={row.original.createTime} />
    }
  ]

  if (permissions.canUpdate || permissions.canTest || permissions.canDelete) {
    columns.push({
      id: 'actions',
      header: () => <div className="text-center">操作</div>,
      enableHiding: false,
      cell: ({ row }) => (
        <RowActions
          datasource={row.original}
          canUpdate={permissions.canUpdate}
          canTest={permissions.canTest}
          canDelete={permissions.canDelete}
          isTesting={permissions.testingId !== null && String(permissions.testingId) === String(row.original.id)}
          onAction={onAction}
        />
      )
    })
  }

  return columns
}
