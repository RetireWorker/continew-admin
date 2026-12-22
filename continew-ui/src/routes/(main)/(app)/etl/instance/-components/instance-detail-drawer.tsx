import type { ReactNode } from 'react'

import { useQuery } from '@tanstack/react-query'
import { Activity } from 'lucide-react'

import { DetailField, DetailGrid } from '@/components/detail-field'
import { EntityDrawer } from '@/components/entity-drawer'
import { StatusBadge, SuccessFailureCell } from '@/components/status-cell'
import { Button } from '@/components/ui/button'
import { ScrollArea } from '@/components/ui/scroll-area'
import { Spinner } from '@/components/ui/spinner'
import {
  ETL_INSTANCE_STATUS_LABELS,
  ETL_RUNNING_INSTANCE_STATUSES,
  ETL_TRIGGER_TYPE_LABELS,
  etlKeys,
  getEtlInstance,
  getInstanceLogs,
  getRealtimeInstanceLogs,
  type InstanceLog
} from '@/lib/api/etl'
import { formatMetricsJson } from '@/lib/etl/metrics'

import { InstanceMetrics } from './instance-metrics'

const STATUS_TONE: Record<string, 'info' | 'success' | 'danger' | 'caution' | 'neutral'> = {
  PENDING_SUBMIT: 'neutral',
  SUBMITTING: 'info',
  RUNNING: 'info',
  SUCCESS: 'success',
  FAILED: 'danger',
  STOPPING: 'caution',
  STOPPED: 'neutral',
  CANCELED: 'neutral'
}

interface InstanceDetailDrawerProps {
  readonly instanceId: number | null
  readonly open: boolean
  readonly onClose: () => void
  readonly onViewJob: (jobId: number | string) => void
}

/** 实例详情抽屉：基本信息、指标、原始响应与实时/执行日志。 */
export function InstanceDetailDrawer({ instanceId, open, onClose, onViewJob }: InstanceDetailDrawerProps) {
  const detail = useQuery({
    queryKey: etlKeys.instanceDetail(instanceId),
    queryFn: () => getEtlInstance(instanceId as number),
    enabled: open && instanceId !== null
  })

  const running = detail.data ? ETL_RUNNING_INSTANCE_STATUSES.has(detail.data.status) : false

  const logs = useQuery({
    queryKey: etlKeys.instanceLogs(instanceId ?? 0, running),
    queryFn: () => (running ? getRealtimeInstanceLogs(instanceId as number) : getInstanceLogs(instanceId as number)),
    enabled: open && instanceId !== null && detail.isSuccess,
    refetchInterval: running ? 3000 : false
  })

  return (
    <EntityDrawer open={open} onClose={onClose} title="实例详情" icon={<Activity className="size-4" />} width={46}>
      <ScrollArea className="min-h-0 flex-1">
        <div className="p-4">
          {detail.isPending ? (
            <div className="flex justify-center py-10 text-muted-foreground">
              <Spinner />
            </div>
          ) : detail.data ? (
            <div className="space-y-4 text-sm">
              <DetailGrid>
                <DetailField label="实例 ID">{detail.data.id}</DetailField>
                <DetailField label="任务名称">
                  {detail.data.jobId ? (
                    <button
                      type="button"
                      className="text-primary hover:underline"
                      onClick={() => onViewJob(detail.data!.jobId)}
                    >
                      {detail.data.jobName || '-'}
                    </button>
                  ) : (
                    '-'
                  )}
                </DetailField>
                <DetailField label="任务编码">
                  {detail.data.jobId ? (
                    <button
                      type="button"
                      className="text-primary hover:underline"
                      onClick={() => onViewJob(detail.data!.jobId)}
                    >
                      {detail.data.jobCode || '-'}
                    </button>
                  ) : (
                    '-'
                  )}
                </DetailField>
                <DetailField label="引擎任务 ID">{detail.data.engineJobId || '-'}</DetailField>
                <DetailField label="触发方式">
                  {ETL_TRIGGER_TYPE_LABELS[detail.data.triggerType] ?? detail.data.triggerType}
                </DetailField>
                <DetailField label="状态">
                  <StatusBadge
                    tone={STATUS_TONE[detail.data.status] ?? 'neutral'}
                    label={ETL_INSTANCE_STATUS_LABELS[detail.data.status] ?? detail.data.status}
                  />
                </DetailField>
                <DetailField label="引擎状态">{detail.data.engineStatus || '-'}</DetailField>
                <DetailField label="耗时">
                  {detail.data.durationMs ? `${(detail.data.durationMs / 1000).toFixed(1)}s` : '-'}
                </DetailField>
                <DetailField label="开始时间">{detail.data.startTime || '-'}</DetailField>
                <DetailField label="结束时间">{detail.data.endTime || '-'}</DetailField>
                <DetailField label="源读取">{detail.data.sourceCount ?? '-'}</DetailField>
                <DetailField label="目标写入">{detail.data.sinkCount ?? '-'}</DetailField>
                <DetailField label="执行结果" className="sm:col-span-2">
                  <SuccessFailureCell
                    status={detail.data.status === 'SUCCESS' ? 1 : detail.data.status === 'FAILED' ? 2 : undefined}
                  />
                </DetailField>
                {detail.data.errorMessage ? (
                  <DetailField label="错误信息" className="sm:col-span-2">
                    <span className="break-all whitespace-pre-wrap text-destructive">{detail.data.errorMessage}</span>
                  </DetailField>
                ) : null}
              </DetailGrid>

              <Section title="指标数据">
                <InstanceMetrics metricsJson={detail.data.metricsJson} />
              </Section>

              {detail.data.rawResponseJson ? (
                <Section title="原始响应 JSON">
                  <JsonBlock json={detail.data.rawResponseJson} />
                </Section>
              ) : null}

              <Section title={running ? '实时日志（每 3 秒刷新）' : '执行日志'}>
                {logs.isPending ? (
                  <div className="flex justify-center py-4 text-muted-foreground">
                    <Spinner />
                  </div>
                ) : logs.data ? (
                  <LogBlocks log={logs.data} />
                ) : (
                  <p className="text-sm text-muted-foreground">暂无日志</p>
                )}
              </Section>
            </div>
          ) : (
            <p className="py-10 text-center text-sm text-muted-foreground">未找到实例</p>
          )}
        </div>
      </ScrollArea>

      <div className="flex justify-end border-t p-3">
        <Button variant="outline" onClick={onClose}>
          关闭
        </Button>
      </div>
    </EntityDrawer>
  )
}

function Section({ title, children }: { readonly title: string; readonly children: ReactNode }) {
  return (
    <div className="space-y-2 border-t pt-3">
      <p className="text-sm font-medium">{title}</p>
      {children}
    </div>
  )
}

function LogBlocks({ log }: { readonly log: InstanceLog }) {
  const hasAny = log.errorMessage || log.metricsJson || log.rawResponseJson || log.engineJobId || log.engineStatus
  if (!hasAny) return <p className="text-sm text-muted-foreground">暂无日志内容</p>
  return (
    <div className="space-y-3">
      {log.errorMessage ? (
        <div className="space-y-1">
          <span className="text-xs text-muted-foreground">错误信息</span>
          <pre className="max-h-48 overflow-auto rounded-md bg-destructive/10 p-3 font-mono text-xs break-all whitespace-pre-wrap text-destructive">
            {log.errorMessage}
          </pre>
        </div>
      ) : null}
      {log.metricsJson ? (
        <div className="space-y-1">
          <span className="text-xs text-muted-foreground">指标日志</span>
          <JsonBlock json={log.metricsJson} />
        </div>
      ) : null}
      {log.rawResponseJson ? (
        <div className="space-y-1">
          <span className="text-xs text-muted-foreground">原始响应日志</span>
          <JsonBlock json={log.rawResponseJson} />
        </div>
      ) : null}
      {log.engineJobId || log.engineStatus ? (
        <div className="grid grid-cols-1 gap-2 text-xs sm:grid-cols-3">
          <DetailField label="引擎任务 ID">{log.engineJobId || '-'}</DetailField>
          <DetailField label="引擎状态">{log.engineStatus || '-'}</DetailField>
          <DetailField label="重试次数">{log.retryCount ?? 0}</DetailField>
        </div>
      ) : null}
    </div>
  )
}

function JsonBlock({ json }: { readonly json: string }) {
  return (
    <pre className="max-h-60 overflow-auto rounded-md bg-muted/50 p-3 font-mono text-xs break-all whitespace-pre-wrap">
      {formatMetricsJson(json) || json}
    </pre>
  )
}
