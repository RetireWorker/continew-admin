import * as React from 'react'

import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Clock } from 'lucide-react'

import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'
import { Field, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import { disableEtlJobSchedule, enableEtlJobSchedule, etlKeys, type EtlJobResp } from '@/lib/api/etl'

const CRON_PRESETS = [
  { label: '每分钟', value: '0 * * * * ?' },
  { label: '每 30 分钟', value: '0 0/30 * * * ?' },
  { label: '每小时', value: '0 0 * * * ?' },
  { label: '每天零点', value: '0 0 0 * * ?' },
  { label: '每月 1 日零点', value: '0 0 0 1 * ?' },
  { label: '每周日零点', value: '0 0 0 ? * 1' }
]

interface ScheduleDialogProps {
  readonly job: EtlJobResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/** 调度配置：绑定 Cron 启停任务调度（后端经 Snail Job 执行）。 */
export function ScheduleDialog({ job, open, onClose }: ScheduleDialogProps) {
  const [cron, setCron] = React.useState('')
  const [description, setDescription] = React.useState('')
  const [error, setError] = React.useState<string | null>(null)
  const queryClient = useQueryClient()

  React.useEffect(() => {
    if (open && job) {
      setCron(job.scheduleCron ?? '')
      setDescription('')
      setError(null)
    }
  }, [open, job])

  const invalidate = () => {
    void queryClient.invalidateQueries({ queryKey: etlKeys.jobLists() })
  }

  const enable = useMutation({
    mutationFn: () =>
      enableEtlJobSchedule(job!.id, { cron: cron.trim(), description: description.trim() || undefined }),
    onSuccess: () => {
      toast.add({ title: '调度已启用', type: 'success' })
      invalidate()
      onClose()
    }
  })

  const disable = useMutation({
    mutationFn: () => disableEtlJobSchedule(job!.id),
    onSuccess: () => {
      toast.add({ title: '调度已停用', type: 'success' })
      invalidate()
      onClose()
    }
  })

  const submitting = enable.isPending || disable.isPending

  const submit = () => {
    if (!cron.trim()) {
      setError('请输入 Cron 表达式')
      return
    }
    setError(null)
    enable.mutate()
  }

  return (
    <Dialog open={open} onOpenChange={next => (!next && !submitting ? onClose() : undefined)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Clock className="size-4" />
            调度配置 - {job?.jobName}
          </DialogTitle>
          <DialogDescription>使用 Cron 表达式绑定任务调度，启用后由调度中心按周期执行。</DialogDescription>
        </DialogHeader>

        <div className="space-y-3">
          <Field data-invalid={Boolean(error)}>
            <FieldLabel>Cron 表达式</FieldLabel>
            <Input
              value={cron}
              maxLength={128}
              className="font-mono"
              placeholder="如：0 * * * * ?（每分钟执行）"
              onChange={event => setCron(event.target.value)}
            />
            {error ? <FieldError>{error}</FieldError> : null}
          </Field>
          <div className="flex flex-wrap gap-1">
            {CRON_PRESETS.map(preset => (
              <button
                key={preset.value}
                type="button"
                className="rounded bg-muted px-2 py-0.5 text-xs text-muted-foreground hover:bg-muted/70"
                onClick={() => setCron(preset.value)}
              >
                {preset.label}
              </button>
            ))}
          </div>
          <Field>
            <FieldLabel>描述</FieldLabel>
            <Textarea
              value={description}
              maxLength={255}
              rows={2}
              placeholder="调度描述（可选）"
              onChange={event => setDescription(event.target.value)}
            />
          </Field>
        </div>

        <DialogFooter className="mt-2">
          <Button type="button" variant="ghost" onClick={onClose} disabled={submitting}>
            取消
          </Button>
          {job?.scheduleStatus === 'ENABLED' ? (
            <Button
              type="button"
              variant="outline"
              className="text-status-caution-foreground"
              disabled={submitting}
              onClick={() => disable.mutate()}
            >
              {disable.isPending ? <Spinner /> : null}
              停用调度
            </Button>
          ) : null}
          <Button type="button" disabled={submitting} onClick={submit}>
            {enable.isPending ? <Spinner /> : null}
            启用调度
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
