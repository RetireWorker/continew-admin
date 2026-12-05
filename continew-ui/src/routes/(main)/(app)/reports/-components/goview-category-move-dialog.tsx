import * as React from 'react'

import { useQueryClient } from '@tanstack/react-query'

import { FolderInput } from 'lucide-react'

import { ParentTreeSelect } from '@/components/parent-tree-select'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'
import { Field, FieldDescription, FieldLabel } from '@/components/ui/field'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { goviewKeys, updateGoviewCategory, type GoviewCategoryBizType, type GoviewCategoryNode } from '@/lib/api/goview'
import { toGoviewCategoryPickerData } from '@/lib/goview-category'

interface GoviewCategoryMoveDialogProps {
  readonly bizType: GoviewCategoryBizType
  readonly category: GoviewCategoryNode | null
  readonly categories: readonly GoviewCategoryNode[]
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * 移动分类：只改 parentId，不改名称与排序。
 *
 * 自身与全部子孙在树里禁用，后端仍会再校验一次成环；`"0"` 表示移动到根分类。
 */
export function GoviewCategoryMoveDialog({
  bizType,
  category,
  categories,
  open,
  onClose
}: GoviewCategoryMoveDialogProps) {
  const queryClient = useQueryClient()
  const [parentId, setParentId] = React.useState('0')
  const [isSubmitting, setIsSubmitting] = React.useState(false)

  React.useEffect(() => {
    if (open && category) {
      setParentId(category.parentId || '0')
    }
  }, [open, category])

  const submit = async () => {
    if (!category) {
      return
    }

    setIsSubmitting(true)

    try {
      await updateGoviewCategory(category.id, { name: category.name, parentId })
    } catch {
      // The HTTP layer already shows the backend message verbatim; keep the dialog open.
      setIsSubmitting(false)
      return
    }

    setIsSubmitting(false)
    onClose()
    void queryClient.invalidateQueries({ queryKey: goviewKeys.categoryTree(bizType) })
    void queryClient.invalidateQueries({
      queryKey: bizType === 'report' ? goviewKeys.lists() : goviewKeys.datasetsRoot()
    })
    toast.add({ title: '移动分类成功', type: 'success' })
  }

  return (
    <Dialog
      open={open}
      onOpenChange={nextOpen => {
        if (!nextOpen && !isSubmitting) {
          onClose()
        }
      }}
    >
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <FolderInput className="size-4" />
            移动分类
          </DialogTitle>
          <DialogDescription>
            {category ? `选择「${category.name}」的新上级分类，移动到根分类时选「根分类」` : '选择新的上级分类'}
          </DialogDescription>
        </DialogHeader>

        <form
          className="flex flex-col gap-4"
          onSubmit={event => {
            event.preventDefault()
            void submit()
          }}
        >
          <Field className="gap-1.5">
            <FieldLabel>上级分类</FieldLabel>
            <ParentTreeSelect
              data={[...categories]}
              currentId={category?.id}
              toNodeData={toGoviewCategoryPickerData}
              value={parentId === '0' ? null : parentId}
              onChange={value => setParentId(value === null ? '0' : String(value))}
              disabled={isSubmitting}
              placeholder="根分类"
              searchPlaceholder="搜索分类"
              emptyText="暂无分类"
              allOptionLabel="根分类"
            />
            <FieldDescription>当前分类及其子孙不可选</FieldDescription>
          </Field>

          <DialogFooter>
            <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
              取消
            </Button>
            <Button type="submit" disabled={isSubmitting || !category}>
              {isSubmitting ? (
                <>
                  <Spinner />
                  移动中
                </>
              ) : (
                '移动'
              )}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
