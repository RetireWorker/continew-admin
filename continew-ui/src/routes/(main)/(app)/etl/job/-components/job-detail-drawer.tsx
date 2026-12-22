import { useQuery } from '@tanstack/react-query'
import { Workflow } from 'lucide-react'

import { DetailField, DetailGrid } from '@/components/detail-field'
import { EntityDrawer } from '@/components/entity-drawer'
import { StatusBadge } from '@/components/status-cell'
import { ScrollArea } from '@/components/ui/scroll-area'
import { Spinner } from '@/components/ui/spinner'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { ETL_JOB_STATUS_LABELS, ETL_SYNC_MODE_LABELS, etlKeys, getEtlJob, type EtlJobResp } from '@/lib/api/etl'

interface JobDetailDrawerProps {
  readonly jobId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

const SCHEDULE_LABELS: Record<string, string> = {
  UNBOUND: '未绑定',
  ENABLED: '已启用',
  DISABLED: '已停用'
}

/** 任务详情抽屉：基本信息、数据源信息、各类配置 JSON。 */
export function JobDetailDrawer({ jobId, open, onClose }: JobDetailDrawerProps) {
  const detail = useQuery({
    queryKey: etlKeys.jobDetail(jobId),
    queryFn: () => getEtlJob(jobId as string | number),
    enabled: open && jobId !== null
  })

  return (
    <EntityDrawer open={open} onClose={onClose} title="任务详情" icon={<Workflow className="size-4" />} width={46}>
      <ScrollArea className="min-h-0 flex-1">
        <div className="p-4">
          {detail.isPending ? (
            <div className="flex justify-center py-10 text-muted-foreground">
              <Spinner />
            </div>
          ) : detail.data ? (
            <JobDetailBody detail={detail.data} />
          ) : (
            <p className="py-10 text-center text-sm text-muted-foreground">未找到任务</p>
          )}
        </div>
      </ScrollArea>
    </EntityDrawer>
  )
}

function JobDetailBody({ detail }: { readonly detail: EtlJobResp }) {
  const configTabs = [
    { key: 'jobConfig', label: '任务配置', json: detail.jobConfigJson },
    { key: 'fieldMapping', label: '字段映射', json: detail.fieldMappingJson },
    { key: 'transform', label: '转换规则', json: detail.transformConfigJson },
    { key: 'incremental', label: '增量配置', json: detail.incrementalConfigJson },
    { key: 'published', label: '已发布配置', json: detail.publishedConfigJson }
  ].filter(item => Boolean(item.json))

  return (
    <div className="space-y-4 text-sm">
      <div className="flex items-center gap-2">
        <span className="text-base font-semibold">{detail.jobName}</span>
        <span className="rounded bg-primary/10 px-1.5 py-0.5 font-mono text-xs text-primary">{detail.jobCode}</span>
      </div>

      <DetailGrid>
        <DetailField label="任务名称">{detail.jobName}</DetailField>
        <DetailField label="任务编码">{detail.jobCode}</DetailField>
        <DetailField label="分类">{detail.categoryName || '-'}</DetailField>
        <DetailField label="处理模式">{detail.jobMode === 'BATCH' ? '批处理' : '流处理'}</DetailField>
        <DetailField label="同步模式">
          {ETL_SYNC_MODE_LABELS[detail.syncMode ?? ''] ?? detail.syncMode ?? '-'}
        </DetailField>
        <DetailField label="任务状态">
          <StatusBadge
            tone={detail.status === 'PUBLISHED' ? 'success' : detail.status === 'DISABLED' ? 'danger' : 'neutral'}
            label={ETL_JOB_STATUS_LABELS[detail.status] ?? detail.status}
          />
        </DetailField>
        <DetailField label="调度状态">{SCHEDULE_LABELS[detail.scheduleStatus] ?? detail.scheduleStatus}</DetailField>
        <DetailField label="版本号">{detail.versionNo ?? '-'}</DetailField>
        <DetailField label="创建时间">{detail.createTime ?? '-'}</DetailField>
        <DetailField label="更新时间">{detail.updateTime ?? '-'}</DetailField>
      </DetailGrid>

      <div className="grid grid-cols-1 gap-x-6 gap-y-3 border-t pt-4 sm:grid-cols-2">
        <DetailField label="源连接器类型">{detail.sourceType}</DetailField>
        <DetailField label="目标连接器类型">{detail.sinkType}</DetailField>
        <DetailField label="源数据源 ID">{detail.sourceDatasourceId ?? '-'}</DetailField>
        <DetailField label="目标数据源 ID">{detail.sinkDatasourceId ?? '-'}</DetailField>
        <DetailField label="源表">{detail.sourceTable || '-'}</DetailField>
        <DetailField label="目标表">{detail.sinkTable || '-'}</DetailField>
        {detail.incrementalColumn ? <DetailField label="增量字段">{detail.incrementalColumn}</DetailField> : null}
        {detail.incrementalMode ? <DetailField label="增量模式">{detail.incrementalMode}</DetailField> : null}
      </div>

      {detail.sourceSql ? (
        <div className="flex flex-col gap-1">
          <span className="text-muted-foreground">源 SQL</span>
          <pre className="max-h-60 overflow-auto rounded-md bg-muted/50 p-3 font-mono text-xs break-all whitespace-pre-wrap">
            {detail.sourceSql}
          </pre>
        </div>
      ) : null}

      {configTabs.length > 0 ? (
        <Tabs defaultValue={configTabs[0].key}>
          <TabsList>
            {configTabs.map(item => (
              <TabsTrigger key={item.key} value={item.key}>
                {item.label}
              </TabsTrigger>
            ))}
          </TabsList>
          {configTabs.map(item => (
            <TabsContent key={item.key} value={item.key}>
              <pre className="max-h-96 overflow-auto rounded-md bg-muted/50 p-3 font-mono text-xs break-all whitespace-pre-wrap">
                {prettyJson(item.json)}
              </pre>
            </TabsContent>
          ))}
        </Tabs>
      ) : null}

      {detail.remark ? (
        <div className="flex flex-col gap-1 border-t pt-3">
          <span className="text-muted-foreground">备注</span>
          <span>{detail.remark}</span>
        </div>
      ) : null}
    </div>
  )
}

function prettyJson(json?: string): string {
  if (!json) return '-'
  try {
    return JSON.stringify(JSON.parse(json), null, 2)
  } catch {
    return json
  }
}
