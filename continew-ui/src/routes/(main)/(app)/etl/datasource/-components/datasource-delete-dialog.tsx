import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { deleteEtlDatasource, etlKeys, type EtlDataSourceResp } from '@/lib/api/etl'

interface EtlDatasourceDeleteDialogProps {
  readonly datasource: EtlDataSourceResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/** 删除数据源；被任务引用的数据源后端会拒绝并带回原因。 */
export function EtlDatasourceDeleteDialog({ datasource, open, onClose }: EtlDatasourceDeleteDialogProps) {
  const shown = useLastRecord(datasource)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title="删除数据源"
      description={
        shown ? `是否确定删除数据源「${shown.name}」？被任务引用的数据源无法删除。` : '是否确定删除该数据源？'
      }
      disabled={!datasource}
      action={async () => {
        if (datasource) {
          await deleteEtlDatasource(datasource.id)
        }
      }}
      invalidateKeys={[etlKeys.datasourceLists(), etlKeys.datasourceOptions()]}
    />
  )
}
