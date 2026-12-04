import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { deleteGoviewDataset, goviewKeys, type GoviewDatasetResp } from '@/lib/api/goview'

interface DatasetDeleteDialogProps {
  /** The dataset being deleted, or `null` before one is selected. */
  readonly dataset: GoviewDatasetResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * Confirms deleting a dataset, warning that the big-screen charts bound to its code stop working.
 *
 * There is no back-reference check to make here: the code is what GoView requests, so the copy states
 * the consequence instead of implying the backend would have refused.
 */
export function DatasetDeleteDialog({ dataset, open, onClose }: DatasetDeleteDialogProps) {
  const shownDataset = useLastRecord(dataset)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title="删除数据集"
      description={
        shownDataset
          ? `是否确定删除数据集「${shownDataset.name}」？引用 /dataset/${shownDataset.code} 的图表将无法取数`
          : '是否确定删除该数据集？引用它的图表将无法取数'
      }
      disabled={!dataset}
      action={async () => {
        if (dataset) {
          await deleteGoviewDataset(dataset.id)
        }
      }}
      invalidateKeys={[goviewKeys.datasetsRoot()]}
    />
  )
}
