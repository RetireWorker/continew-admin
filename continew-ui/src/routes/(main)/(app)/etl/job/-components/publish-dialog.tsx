import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Upload } from 'lucide-react'

import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'
import { Field, FieldLabel } from '@/components/ui/field'
import { Spinner } from '@/components/ui/spinner'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { etlKeys, previewEtlJobConfig, publishEtlJob } from '@/lib/api/etl'

interface PublishDialogProps {
  readonly jobId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

/** 发布版本：先展示渲染预览与未替换占位符，再确认发布。 */
export function PublishDialog({ jobId, open, onClose }: PublishDialogProps) {
  const [publishNote, setPublishNote] = React.useState('')
  const queryClient = useQueryClient()

  const preview = useQuery({
    queryKey: [...etlKeys.jobDetail(jobId), 'preview'] as const,
    queryFn: ({ signal }) => previewEtlJobConfig(jobId as string | number, signal),
    enabled: open && jobId !== null
  })

  React.useEffect(() => {
    if (!open) setPublishNote('')
  }, [open])

  const mutation = useMutation({
    mutationFn: () => publishEtlJob(jobId as string | number, { publishNote: publishNote.trim() || undefined }),
    onSuccess: () => {
      toast.add({ title: '任务发布成功', type: 'success' })
      onClose()
      void queryClient.invalidateQueries({ queryKey: etlKeys.jobLists() })
    }
  })

  const placeholders = preview.data?.placeholders ?? []

  return (
    <Dialog open={open} onOpenChange={next => (!next && !mutation.isPending ? onClose() : undefined)}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Upload className="size-4" />
            发布版本
          </DialogTitle>
          <DialogDescription>发布前请核对渲染结果与占位符，确认后将生成新版本快照。</DialogDescription>
        </DialogHeader>

        <div className="space-y-3">
          <Field>
            <FieldLabel>发布预览</FieldLabel>
            {preview.isPending ? (
              <div className="flex justify-center py-6 text-muted-foreground">
                <Spinner />
              </div>
            ) : preview.isError ? (
              <Alert variant="destructive">
                <AlertDescription>预览加载失败</AlertDescription>
              </Alert>
            ) : (
              <>
                {placeholders.length > 0 ? (
                  <Alert>
                    <AlertDescription>检测到未替换占位符：{placeholders.join('、')}，请确认后再发布。</AlertDescription>
                  </Alert>
                ) : null}
                <pre className="max-h-80 overflow-auto rounded-md bg-muted/50 p-3 font-mono text-xs break-all whitespace-pre-wrap">
                  {formatJson(preview.data?.renderedConfig ?? '')}
                </pre>
              </>
            )}
          </Field>

          <Field>
            <FieldLabel>版本说明</FieldLabel>
            <Textarea
              value={publishNote}
              maxLength={500}
              rows={3}
              placeholder="请输入版本说明（可选）"
              onChange={event => setPublishNote(event.target.value)}
            />
          </Field>
        </div>

        <DialogFooter className="mt-2">
          <Button type="button" variant="outline" onClick={onClose} disabled={mutation.isPending}>
            取消
          </Button>
          <Button type="button" onClick={() => mutation.mutate()} disabled={mutation.isPending || preview.isPending}>
            {mutation.isPending ? <Spinner /> : null}
            确认发布
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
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
