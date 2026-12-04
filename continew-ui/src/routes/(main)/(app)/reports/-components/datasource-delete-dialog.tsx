import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { deleteGoviewDatasource, goviewKeys, type GoviewDatasourceResp } from '@/lib/api/goview'

interface DatasourceDeleteDialogProps {
  /** The datasource being deleted, or `null` before one is selected. */
  readonly datasource: GoviewDatasourceResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * Confirms deleting a datasource.
 *
 * The backend refuses the call while datasets still reference the row and answers with the reference
 * count in its `msg`; that message is what the user needs, so the failure is surfaced by the HTTP
 * layer's toast instead of being swallowed here.
 */
export function DatasourceDeleteDialog({ datasource, open, onClose }: DatasourceDeleteDialogProps) {
  const shownDatasource = useLastRecord(datasource)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title="删除数据源"
      description={
        shownDatasource
          ? `是否确定删除数据源「${shownDatasource.name}」？被数据集引用的数据源无法删除，需先移除其数据集`
          : '是否确定删除该数据源？被数据集引用的数据源无法删除，需先移除其数据集'
      }
      disabled={!datasource}
      action={async () => {
        if (datasource) {
          await deleteGoviewDatasource(datasource.id)
        }
      }}
      invalidateKeys={[goviewKeys.datasourcesRoot(), goviewKeys.datasetsRoot()]}
    />
  )
}
