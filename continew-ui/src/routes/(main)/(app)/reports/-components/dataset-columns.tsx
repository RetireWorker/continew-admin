import type { ColumnDef } from '@tanstack/react-table'
import { Braces, Pen, Table2, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { CopyButton } from '@/components/copy-button'
import { Button } from '@/components/ui/button'
import { DropdownMenuItem } from '@/components/ui/dropdown-menu'
import { toGoviewDatasetParams, type GoviewDatasetResp } from '@/lib/api/goview'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import type { DataTableFeatures } from '@/lib/data-table-features'

/** The row actions the table raises; the screen decides which of them the user may trigger. */
export type DatasetAction = 'edit' | 'delete'

/** Labels for the columns whose header is a node, which the hide-columns menu cannot read. */
export const DATASET_COLUMN_LABELS: Record<string, string> = {
  status: '状态',
  params: '参数'
}

interface DatasetColumnOptions {
  /** Index of the first row on the current page, so 序号 stays continuous across pages. */
  readonly rowOffset: number
  /** Resolves a datasource id to its name, from the screen's option query. */
  readonly datasourceName: (id: string | number) => string | null
  /** Resolves the row's category id to a display name from the shared category tree. */
  readonly categoryName: (categoryId: string | null | undefined) => string
  readonly canUpdate: boolean
  readonly canDelete: boolean
  readonly onAction: (action: DatasetAction, dataset: GoviewDatasetResp) => void
}

/** `datasourceName` when the backend joined it, then the option list, then the id itself. */
function DatasourceCell({
  dataset,
  datasourceName
}: Pick<DatasetColumnOptions, 'datasourceName'> & { dataset: GoviewDatasetResp }) {
  const label = dataset.datasourceName ?? datasourceName(dataset.datasourceId) ?? `数据源 #${dataset.datasourceId}`

  return (
    <div className="flex min-w-0 items-center gap-1.5">
      <Table2 className="size-3.5 shrink-0 text-muted-foreground" />
      <TextCell value={label} maxWidth="max-w-40" />
    </div>
  )
}

/** Parameter count plus the declared names, so a reader sees what a dataset needs without opening it. */
function ParamsCell({ dataset }: { dataset: GoviewDatasetResp }) {
  const params = toGoviewDatasetParams(dataset.params)

  if (params.length === 0) {
    return <span className="text-muted-foreground">{EMPTY_PLACEHOLDER}</span>
  }

  const summary = params.map(param => (param.required ? `${param.name}*` : param.name)).join('、')

  return (
    <span className="flex min-w-0 items-center gap-1.5" title={summary}>
      <Braces className="size-3.5 shrink-0 text-muted-foreground" />
      <span className="truncate font-mono text-xs">{summary}</span>
    </span>
  )
}

type RowActionsProps = Omit<DatasetColumnOptions, 'rowOffset' | 'datasourceName' | 'categoryName'> & {
  readonly dataset: GoviewDatasetResp
}

function RowActions({ dataset, canUpdate, canDelete, onAction }: RowActionsProps) {
  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu
        showMenu={canDelete}
        primary={
          canUpdate ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label="修改数据集"
              title="修改数据集"
              onClick={() => onAction('edit', dataset)}
            >
              <Pen />
            </Button>
          ) : null
        }
      >
        {canDelete ? (
          <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', dataset)}>
            <Trash2 />
            删除
          </DropdownMenuItem>
        ) : null}
      </RowActionsMenu>
    </div>
  )
}

/** Builds the dataset table columns: 序号/名称/编码/数据源/参数/行数上限/状态/更新时间/操作. */
export function createDatasetColumns({ rowOffset, onAction, ...options }: DatasetColumnOptions) {
  const columns: ColumnDef<DataTableFeatures, GoviewDatasetResp>[] = [
    {
      id: 'index',
      header: '序号',
      enableHiding: false,
      cell: ({ row }) => <div className="tabular-nums">{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'name',
      header: '名称',
      cell: ({ row }) => <TextCell value={row.original.name} maxWidth="max-w-40" className="font-medium" />
    },
    {
      accessorKey: 'code',
      header: '编码',
      cell: ({ row }) => (
        <div className="flex min-w-0 items-center gap-1">
          <TextCell value={row.original.code} maxWidth="max-w-40" className="font-mono text-xs" />
          <CopyButton value={String(row.original.code)} label="复制编码" />
        </div>
      )
    },
    {
      id: 'datasourceId',
      header: '数据源',
      cell: ({ row }) => <DatasourceCell dataset={row.original} datasourceName={options.datasourceName} />
    },
    {
      id: 'categoryId',
      header: '分类',
      cell: ({ row }) => <TextCell value={options.categoryName(row.original.categoryId)} maxWidth="max-w-32" />
    },
    {
      id: 'params',
      header: '参数',
      cell: ({ row }) => <ParamsCell dataset={row.original} />
    },
    {
      accessorKey: 'maxRows',
      header: '行数上限',
      cell: ({ row }) => <div className="tabular-nums">{row.original.maxRows}</div>
    },
    {
      id: 'status',
      header: '状态',
      cell: ({ row }) => <StatusCell status={row.original.status} />
    },
    {
      accessorKey: 'updateTime',
      header: '更新时间',
      cell: ({ row }) => <TextCell value={row.original.updateTime ?? row.original.createTime} />
    }
  ]

  if (options.canUpdate || options.canDelete) {
    columns.push({
      id: 'actions',
      header: () => <div className="text-center">操作</div>,
      enableHiding: false,
      cell: ({ row }) => (
        <RowActions
          dataset={row.original}
          canUpdate={options.canUpdate}
          canDelete={options.canDelete}
          onAction={onAction}
        />
      )
    })
  }

  return columns
}
