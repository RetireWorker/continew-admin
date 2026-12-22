import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { etlKeys, type EtlJobCategoryResp } from '@/lib/api/etl'

interface EtlCategoryDeleteDialogProps {
  readonly category: EtlJobCategoryResp | null
  readonly open: boolean
  readonly onClose: () => void
  readonly onDelete: (id: string) => Promise<unknown>
}

/** 删除分类；被任务引用时后端会拒绝并把原因带回。 */
export function EtlCategoryDeleteDialog({ category, open, onClose, onDelete }: EtlCategoryDeleteDialogProps) {
  const shown = useLastRecord(category)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title="删除分类"
      description={shown ? `是否确定删除分类「${shown.name}」？被任务引用的分类无法删除。` : '是否确定删除该分类？'}
      disabled={!category}
      action={async () => {
        if (category) {
          await onDelete(category.id)
        }
      }}
      invalidateKeys={[etlKeys.categoryLists(), etlKeys.categoryOptions(), etlKeys.jobLists()]}
    />
  )
}
