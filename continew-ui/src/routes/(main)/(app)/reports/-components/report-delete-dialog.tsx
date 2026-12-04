import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { deleteGoviewProject, goviewKeys, type GoviewProjectResp } from '@/lib/api/goview'

interface ReportDeleteDialogProps {
  /** The project being deleted, or `null` before one is selected. */
  readonly project: GoviewProjectResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function ReportDeleteDialog({ project, open, onClose }: ReportDeleteDialogProps) {
  // Keep the last project while the dialog animates out, so its name does not vanish mid-close.
  const shownProject = useLastRecord(project)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title="删除报表"
      description={
        shownProject
          ? `是否确定删除报表「${shownProject.projectName}」？删除后不可恢复，已发布快照同时失效`
          : '是否确定删除该报表？删除后不可恢复，已发布快照同时失效'
      }
      disabled={!project}
      action={async () => {
        if (project) {
          await deleteGoviewProject(project.id)
        }
      }}
      invalidateKeys={[goviewKeys.all]}
    />
  )
}
