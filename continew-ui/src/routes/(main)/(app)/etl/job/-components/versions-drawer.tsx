import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { History } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import { ScrollArea } from '@/components/ui/scroll-area'
import { Spinner } from '@/components/ui/spinner'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { toast } from '@/components/ui/toast'
import {
  etlKeys,
  getEtlJobVersionDetail,
  listEtlJobVersions,
  rollbackEtlJobVersion,
  type EtlJobVersionItem
} from '@/lib/api/etl'

interface VersionsDrawerProps {
  readonly jobId: string | number | null
  readonly currentVersionNo?: number
  readonly open: boolean
  readonly onClose: () => void
  readonly onRolledBack?: () => void
}

/** 任务版本发布历史：查看版本内容、回退到历史版本。 */
export function VersionsDrawer({ jobId, currentVersionNo, open, onClose, onRolledBack }: VersionsDrawerProps) {
  const [contentVersion, setContentVersion] = React.useState<EtlJobVersionItem | null>(null)
  const queryClient = useQueryClient()

  const versions = useQuery({
    queryKey: etlKeys.jobVersions(jobId),
    queryFn: () => listEtlJobVersions(jobId as string | number),
    enabled: open && jobId !== null
  })

  const detail = useQuery({
    queryKey: etlKeys.jobVersionDetail(jobId, contentVersion?.id ?? null),
    queryFn: () => getEtlJobVersionDetail(jobId as string | number, contentVersion!.id),
    enabled: contentVersion !== null
  })

  const rollback = useMutation({
    mutationFn: (version: EtlJobVersionItem) => rollbackEtlJobVersion(jobId as string | number, version.id),
    onSuccess: (_data, version) => {
      void queryClient.invalidateQueries({ queryKey: etlKeys.jobVersions(jobId) })
      void queryClient.invalidateQueries({ queryKey: etlKeys.jobLists() })
      onRolledBack?.()
      toast.add({ title: `已回退到 v${version.versionNo}`, type: 'success' })
    }
  })

  const rows = versions.data ?? []

  return (
    <>
      <EntityDrawer
        open={open}
        onClose={onClose}
        title="任务版本发布历史"
        icon={<History className="size-4" />}
        width={46}
      >
        <ScrollArea className="min-h-0 flex-1">
          <div className="p-4">
            {versions.isPending ? (
              <div className="flex justify-center py-10 text-muted-foreground">
                <Spinner />
              </div>
            ) : (
              <div className="overflow-auto rounded-md border">
                <Table>
                  <TableHeader>
                    <TableRow>
                      <TableHead className="w-28 text-center">版本号</TableHead>
                      <TableHead>发布说明</TableHead>
                      <TableHead className="w-40">发布时间</TableHead>
                      <TableHead className="w-40 text-center">操作</TableHead>
                    </TableRow>
                  </TableHeader>
                  <TableBody>
                    {rows.length === 0 ? (
                      <TableRow>
                        <TableCell colSpan={4} className="py-6 text-center text-sm text-muted-foreground">
                          暂无发布版本
                        </TableCell>
                      </TableRow>
                    ) : (
                      rows.map(row => {
                        const isCurrent = row.versionNo === currentVersionNo
                        return (
                          <TableRow key={row.id}>
                            <TableCell className="text-center">
                              <Badge variant="outline">v{row.versionNo}</Badge>
                              {isCurrent ? (
                                <Badge className="ml-1" variant="secondary">
                                  当前
                                </Badge>
                              ) : null}
                            </TableCell>
                            <TableCell className="max-w-48 truncate" title={row.publishNote}>
                              {row.publishNote || '-'}
                            </TableCell>
                            <TableCell>{row.publishedTime ?? '-'}</TableCell>
                            <TableCell>
                              <div className="flex items-center justify-center gap-2">
                                <Button variant="link" size="sm" onClick={() => setContentVersion(row)}>
                                  查看内容
                                </Button>
                                {!isCurrent ? (
                                  <Button
                                    variant="link"
                                    size="sm"
                                    className="text-status-caution-foreground"
                                    disabled={rollback.isPending}
                                    onClick={() => rollback.mutate(row)}
                                  >
                                    回退到此版本
                                  </Button>
                                ) : null}
                              </div>
                            </TableCell>
                          </TableRow>
                        )
                      })
                    )}
                  </TableBody>
                </Table>
              </div>
            )}
          </div>
        </ScrollArea>
      </EntityDrawer>

      <EntityDrawer
        open={contentVersion !== null}
        onClose={() => setContentVersion(null)}
        title={contentVersion ? `版本 v${contentVersion.versionNo} 配置内容` : '版本内容'}
        width={48}
      >
        <ScrollArea className="min-h-0 flex-1">
          <div className="space-y-4 p-4">
            {detail.isPending ? (
              <div className="flex justify-center py-10 text-muted-foreground">
                <Spinner />
              </div>
            ) : detail.data ? (
              <>
                <VersionBlock title="配置快照（发布时任务配置）" json={detail.data.configSnapshotJson} />
                <VersionBlock title="渲染后配置（SeaTunnel 执行配置）" json={detail.data.renderedConfigJson} />
              </>
            ) : null}
          </div>
        </ScrollArea>
      </EntityDrawer>
    </>
  )
}

function VersionBlock({ title, json }: { readonly title: string; readonly json?: string }) {
  return (
    <div className="flex flex-col gap-1">
      <span className="text-sm font-medium">{title}</span>
      <pre className="max-h-80 overflow-auto rounded-md bg-muted/50 p-3 font-mono text-xs break-all whitespace-pre-wrap">
        {formatJson(json)}
      </pre>
    </div>
  )
}

function formatJson(json?: string): string {
  if (!json) return '-'
  try {
    return JSON.stringify(JSON.parse(json), null, 2)
  } catch {
    return json
  }
}
