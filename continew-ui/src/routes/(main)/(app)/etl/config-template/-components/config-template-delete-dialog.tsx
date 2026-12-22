import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { etlKeys, type EtlConfigTemplateResp } from '@/lib/api/etl'

interface EtlConfigTemplateDeleteDialogProps {
  readonly template: EtlConfigTemplateResp | null
  readonly open: boolean
  readonly onClose: () => void
  readonly onDelete: (id: string) => Promise<unknown>
}

export function EtlConfigTemplateDeleteDialog({
  template,
  open,
  onClose,
  onDelete
}: EtlConfigTemplateDeleteDialogProps) {
  const shown = useLastRecord(template)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title="删除配置模板"
      description={shown ? `是否确定删除模板「${shown.name}」？删除后不可恢复。` : '是否确定删除该模板？'}
      disabled={!template}
      action={async () => {
        if (template) {
          await onDelete(template.id)
        }
      }}
      invalidateKeys={[etlKeys.templateLists(), etlKeys.templateOptions()]}
    />
  )
}
