import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { FolderTree } from 'lucide-react'

import { ParentTreeSelect } from '@/components/parent-tree-select'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'
import { Field, FieldDescription, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import {
  createGoviewCategory,
  goviewKeys,
  updateGoviewCategory,
  type GoviewCategoryBizType,
  type GoviewCategoryNode
} from '@/lib/api/goview'
import { toGoviewCategoryPickerData } from '@/lib/goview-category'

const integerField = (label: string, min: number, max: number) =>
  z
    .string()
    .refine(
      value => /^\d+$/.test(value) && Number(value) >= min && Number(value) <= max,
      `${label}需为 ${min}-${max} 的整数`
    )

const formSchema = z.object({
  name: z.string().trim().min(1, '请输入分类名称').max(100, '分类名称长度不能超过 100 个字符'),
  parentId: z.string(),
  sort: integerField('排序', 0, 999999)
})

type FormValues = z.infer<typeof formSchema>

interface GoviewCategoryFormDialogProps {
  readonly mode: 'create' | 'rename'
  readonly bizType: GoviewCategoryBizType
  /** 修改时的分类；新增时为 null。 */
  readonly category: GoviewCategoryNode | null
  /** 新增子分类时的父分类；根分类为 `"0"`。 */
  readonly defaultParentId?: string
  readonly categories: readonly GoviewCategoryNode[]
  readonly open: boolean
  readonly onClose: () => void
}

function toFormValues(category: GoviewCategoryNode | null, defaultParentId = '0'): FormValues {
  return category
    ? { name: category.name, parentId: category.parentId, sort: String(category.sort) }
    : { name: '', parentId: defaultParentId || '0', sort: '0' }
}

/**
 * 新建分类或重命名/改排序。
 *
 * 两个动作共用一个表单，但修改时不发送 parentId：移动有独立入口，避免改个名字顺手把分类
 * 挪到别处。后端拒绝（同级重名、父分类不存在）时保留弹窗，HTTP 层已原样提示后端消息。
 */
export function GoviewCategoryFormDialog({
  mode,
  bizType,
  category,
  defaultParentId = '0',
  categories,
  open,
  onClose
}: GoviewCategoryFormDialogProps) {
  const queryClient = useQueryClient()
  const formRef = React.useRef<HTMLFormElement>(null)
  const isRename = mode === 'rename' && category !== null

  const invalidate = React.useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: goviewKeys.categoryTree(bizType) })
    void queryClient.invalidateQueries({
      queryKey: bizType === 'report' ? goviewKeys.lists() : goviewKeys.datasetsRoot()
    })
  }, [bizType, queryClient])

  const form = useForm({
    defaultValues: toFormValues(category, defaultParentId),
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const name = value.name.trim()
      const sort = Number(value.sort)

      try {
        if (isRename && category) {
          await updateGoviewCategory(category.id, { name, sort })
        } else {
          await createGoviewCategory({ bizType, parentId: value.parentId, name, sort })
        }
      } catch {
        // The HTTP layer already shows the backend message verbatim; keep the dialog open.
        return
      }

      onClose()
      invalidate()
      toast.add({ title: isRename ? '重命名分类成功' : '新建分类成功', type: 'success' })
    }
  })

  useFillFormOnce({
    open,
    isEdit: isRename,
    entityKey: category?.id,
    record: category ?? undefined,
    buildValues: ({ isEdit, record }) => toFormValues(isEdit ? (record ?? null) : null, defaultParentId),
    apply: values => form.reset(values, { keepDefaultValues: true })
  })

  const isSubmitting = useSelector(form.store, state => state.isSubmitting)

  const submit = async () => {
    await form.validate('submit')
    await form.handleSubmit()

    requestAnimationFrame(() => {
      formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus()
    })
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
            <FolderTree className="size-4" />
            {isRename ? '重命名分类' : '新建分类'}
          </DialogTitle>
          <DialogDescription>
            {isRename ? '修改分类名称与排序，不会改变层级' : '分类支持任意层级，保存后可在树中继续新建子分类'}
          </DialogDescription>
        </DialogHeader>

        <form
          ref={formRef}
          noValidate
          className="flex flex-col gap-4"
          onSubmit={event => {
            event.preventDefault()
            void submit()
          }}
        >
          {!isRename ? (
            <form.Field name="parentId">
              {field => (
                <Field className="gap-1.5">
                  <FieldLabel>
                    上级分类
                    <RequiredMark />
                  </FieldLabel>
                  <ParentTreeSelect
                    data={[...categories]}
                    toNodeData={toGoviewCategoryPickerData}
                    value={field.state.value === '0' ? null : field.state.value}
                    onChange={value => field.handleChange(value === null ? '0' : String(value))}
                    disabled={isSubmitting}
                    placeholder="根分类"
                    searchPlaceholder="搜索分类"
                    emptyText="暂无分类"
                    allOptionLabel="根分类"
                  />
                  <FieldDescription>根分类会出现在分类树第一层</FieldDescription>
                </Field>
              )}
            </form.Field>
          ) : null}

          <form.Field name="name" validators={{ onDynamic: formSchema.shape.name }}>
            {field => {
              const invalid = field.state.meta.errors.length > 0

              return (
                <Field className="gap-1.5" data-invalid={invalid}>
                  <FieldLabel htmlFor="goview-category-name">
                    分类名称
                    <RequiredMark />
                  </FieldLabel>
                  <Input
                    id="goview-category-name"
                    name="name"
                    value={field.state.value}
                    maxLength={100}
                    placeholder="例如：销售分析"
                    disabled={isSubmitting}
                    aria-invalid={invalid}
                    onChange={event => field.handleChange(event.target.value)}
                    onBlur={field.handleBlur}
                  />
                  <FieldError errors={field.state.meta.errors} />
                </Field>
              )
            }}
          </form.Field>

          <form.Field name="sort" validators={{ onDynamic: formSchema.shape.sort }}>
            {field => {
              const invalid = field.state.meta.errors.length > 0

              return (
                <Field className="gap-1.5" data-invalid={invalid}>
                  <FieldLabel htmlFor="goview-category-sort">排序</FieldLabel>
                  <Input
                    id="goview-category-sort"
                    name="sort"
                    type="number"
                    min={0}
                    max={999999}
                    value={field.state.value}
                    disabled={isSubmitting}
                    aria-invalid={invalid}
                    onChange={event => field.handleChange(event.target.value)}
                    onBlur={field.handleBlur}
                  />
                  <FieldDescription>数字越小越靠前；相同排序按 ID 升序</FieldDescription>
                  <FieldError errors={field.state.meta.errors} />
                </Field>
              )
            }}
          </form.Field>

          <DialogFooter>
            <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
              取消
            </Button>
            <Button type="submit" disabled={isSubmitting}>
              {isSubmitting ? (
                <>
                  <Spinner />
                  保存中
                </>
              ) : (
                '保存'
              )}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
