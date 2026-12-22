import { useQuery } from '@tanstack/react-query'
import { History } from 'lucide-react'

import { DetailField, DetailGrid } from '@/components/detail-field'
import { EntityDrawer } from '@/components/entity-drawer'
import { ScrollArea } from '@/components/ui/scroll-area'
import { Spinner } from '@/components/ui/spinner'
import { SuccessFailureCell } from '@/components/status-cell'
import { etlKeys, getEtlSqlHistory, type EtlSqlHistoryResp } from '@/lib/api/etl'

import { SqlTypeBadge } from './sql-type-badge'

interface SqlHistoryDetailDrawerProps {
  readonly historyId: number | null
  readonly open: boolean
  readonly onClose: () => void
}

/** SQL 执行历史详情抽屉（源 `sql-history/components/DetailDrawer.vue`）。 */
export function SqlHistoryDetailDrawer({ historyId, open, onClose }: SqlHistoryDetailDrawerProps) {
  const detail = useQuery({
    queryKey: etlKeys.sqlHistoryDetail(historyId),
    queryFn: () => getEtlSqlHistory(historyId as number),
    enabled: open && historyId !== null
  })

  return (
    <EntityDrawer open={open} onClose={onClose} title="执行历史详情" icon={<History className="size-4" />} width={42}>
      <ScrollArea className="min-h-0 flex-1">
        <div className="p-4">
          {detail.isPending ? (
            <div className="flex items-center justify-center py-10 text-muted-foreground">
              <Spinner />
            </div>
          ) : detail.data ? (
            <HistoryBody record={detail.data} />
          ) : (
            <p className="py-10 text-center text-sm text-muted-foreground">未找到执行记录</p>
          )}
        </div>
      </ScrollArea>
    </EntityDrawer>
  )
}

function HistoryBody({ record }: { readonly record: EtlSqlHistoryResp }) {
  return (
    <div className="space-y-4 text-sm">
      <DetailGrid>
        <DetailField label="数据源">{record.datasourceName}</DetailField>
        <DetailField label="SQL 类型">
          <SqlTypeBadge sqlType={record.sqlType} />
        </DetailField>
        <DetailField label="执行状态">
          <SuccessFailureCell status={record.status} />
        </DetailField>
        <DetailField label="影响行数">{record.affectedRows ?? '-'}</DetailField>
        <DetailField label="耗时">
          <span className={record.costMs > 1000 ? 'font-medium text-destructive' : undefined}>{record.costMs}ms</span>
        </DetailField>
        <DetailField label="执行人">{record.createUserString || '-'}</DetailField>
        <DetailField label="执行时间" className="sm:col-span-2">
          {record.createTime ?? '-'}
        </DetailField>
      </DetailGrid>

      <div className="flex flex-col gap-1">
        <span className="text-muted-foreground">SQL 内容</span>
        <pre className="max-h-96 overflow-auto rounded-md bg-muted/50 p-3 font-mono text-xs leading-relaxed break-all whitespace-pre-wrap">
          {record.sqlContent}
        </pre>
      </div>

      {record.errorMessage ? (
        <div className="flex flex-col gap-1">
          <span className="text-muted-foreground">错误信息</span>
          <pre className="max-h-64 overflow-auto rounded-md bg-destructive/10 p-3 font-mono text-xs leading-relaxed break-all whitespace-pre-wrap text-destructive">
            {record.errorMessage}
          </pre>
        </div>
      ) : null}
    </div>
  )
}
