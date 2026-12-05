import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { deleteGoviewCategory, goviewKeys, type GoviewCategoryBizType, type GoviewCategoryNode } from '@/lib/api/goview'

interface GoviewCategoryDeleteDialogProps {
  readonly bizType: GoviewCategoryBizType
  readonly category: GoviewCategoryNode | null
  readonly open: boolean
  readonly onClose: () => void
  readonly onRemoved?: (id: string) => void
}

/**
 * 删除分类。
 *
 * 后端在仍有子分类或仍被报表/数据集引用时拒绝；请求失败的 `msg` 已由 HTTP 层原样 toast，
 * 这里只负责确认与成功后刷新树。失败时弹窗保持打开，用户可直接取消或调整后重试。
 */
export function GoviewCategoryDeleteDialog({
  bizType,
  category,
  open,
  onClose,
  onRemoved
}: GoviewCategoryDeleteDialogProps) {
  const shownCategory = useLastRecord(category)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title="删除分类"
      description={
        shownCategory
          ? `是否确定删除分类「${shownCategory.name}」？分类下仍有子分类或报表/数据集时后端会拒绝`
          : '是否确定删除该分类？分类下仍有子分类或报表/数据集时后端会拒绝'
      }
      disabled={!category}
      action={async () => {
        if (category) {
          await deleteGoviewCategory(category.id)
        }
      }}
      invalidateKeys={[
        goviewKeys.categoryTree(bizType),
        bizType === 'report' ? goviewKeys.lists() : goviewKeys.datasetsRoot()
      ]}
      successMessage="删除分类成功"
      errorMessage="删除分类失败"
      onSuccess={() => {
        if (category) {
          onRemoved?.(category.id)
        }
      }}
    />
  )
}
