import { QueryState } from '@/components/query-state'
import { Badge } from '@/components/ui/badge'
import { Spinner } from '@/components/ui/spinner'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import type { TableColumn } from '@/lib/api/etl'

interface MetadataColumnsTableProps {
  readonly columns: TableColumn[]
  readonly isLoading: boolean
  readonly isError: boolean
  readonly onRetry: () => void
}

/** Read-only column list for the selected table, mirroring the source「字段信息」页签。 */
export function MetadataColumnsTable({ columns, isLoading, isError, onRetry }: MetadataColumnsTableProps) {
  if (isLoading) {
    return (
      <div className="flex h-40 items-center justify-center">
        <Spinner />
      </div>
    )
  }

  if (isError) {
    return <QueryState state="error" onRetry={onRetry} />
  }

  if (columns.length === 0) {
    return <QueryState state="empty" title="暂无字段信息" />
  }

  return (
    <div className="min-h-0 flex-1 overflow-auto rounded-lg border">
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead className="w-52">列名</TableHead>
            <TableHead className="w-40">类型</TableHead>
            <TableHead className="w-24 text-center">长度</TableHead>
            <TableHead className="w-20 text-center">可空</TableHead>
            <TableHead>注释</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {columns.map(column => (
            <TableRow key={column.columnName}>
              <TableCell className="max-w-52 truncate font-mono text-xs" title={column.columnName}>
                {column.columnName}
              </TableCell>
              <TableCell className="max-w-40 truncate" title={column.typeName}>
                {column.typeName}
              </TableCell>
              <TableCell className="text-center tabular-nums">{column.columnSize}</TableCell>
              <TableCell className="text-center">
                {column.nullable ? <Badge variant="secondary">YES</Badge> : <Badge variant="destructive">NO</Badge>}
              </TableCell>
              <TableCell className="max-w-72 truncate text-muted-foreground" title={column.remarks}>
                {column.remarks || '-'}
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </div>
  )
}
