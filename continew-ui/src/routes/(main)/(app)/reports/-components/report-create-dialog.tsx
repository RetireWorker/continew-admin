import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { z } from 'zod'

import { FilePlus2 } from 'lucide-react'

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
  createGoviewProject,
  goviewKeys,
  type GoviewProjectCreateReq,
  type GoviewProjectCreateResp
} from '@/lib/api/goview'

import { GoviewCategoryTreeSelect } from './goview-category-tree-select'

/** 新建报表的默认名称；与列表行编辑表单共用同一 100 字上限。 */
export const DEFAULT_REPORT_NAME = '未命名报表'

const formSchema = z.object({
  projectName: z.string().trim().min(1, '请输入报表名称').max(100, '报表名称长度不能超过 100 个字符'),
  categoryId: z.string()
})

type FormValues = z.infer<typeof formSchema>

const DEFAULT_VALUES: FormValues = { projectName: DEFAULT_REPORT_NAME, categoryId: '' }

/** 表单值 → `POST /goview/admin/projects` 请求体；空分类统一写成 `"0"`。 */
export function toGoviewProjectCreateReq(values: FormValues): GoviewProjectCreateReq {
  return {
    projectName: values.projectName.trim(),
    categoryId: values.categoryId || '0'
  }
}

interface ReportCreateDialogProps {
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * 新建报表：只收集名称与分类，创建成功后直接进入设计器继续搭建内容。
 */
export function ReportCreateDialog({ open, onClose }: ReportCreateDialogProps) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const formRef = React.useRef<HTMLFormElement>(null)

  const form = useForm({
    defaultValues: DEFAULT_VALUES,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      let created: GoviewProjectCreateResp

      try {
        created = await createGoviewProject(toGoviewProjectCreateReq(value))
      } catch {
        // The HTTP layer already shows the backend message verbatim; keep the dialog open.
        return
      }

      onClose()
      void queryClient.invalidateQueries({ queryKey: goviewKeys.lists() })
      toast.add({ title: '新建报表成功', type: 'success' })
      void navigate({ to: '/reports/design', search: { reportId: String(created.id) } })
    }
  })

  useFillFormOnce({
    open,
    isEdit: false,
    entityKey: null,
    buildValues: () => ({ ...DEFAULT_VALUES }),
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
            <FilePlus2 className="size-4" />
            新建报表
          </DialogTitle>
          <DialogDescription>填写名称和分类，创建后将进入设计器</DialogDescription>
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
          <form.Field name="projectName" validators={{ onDynamic: formSchema.shape.projectName }}>
            {field => {
              const invalid = field.state.meta.errors.length > 0

              return (
                <Field className="gap-1.5" data-invalid={invalid}>
                  <FieldLabel htmlFor="report-create-name">
                    报表名称
                    <RequiredMark />
                  </FieldLabel>
                  <Input
                    id="report-create-name"
                    name="projectName"
                    value={field.state.value}
                    maxLength={100}
                    placeholder={DEFAULT_REPORT_NAME}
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

          <form.Field name="categoryId">
            {field => (
              <Field className="gap-1.5">
                <FieldLabel htmlFor="report-create-category">分类</FieldLabel>
                <GoviewCategoryTreeSelect
                  id="report-create-category"
                  bizType="report"
                  value={field.state.value}
                  onChange={field.handleChange}
                  disabled={isSubmitting}
                />
                <FieldDescription>可留空，创建后仍可在报表列表调整分类</FieldDescription>
              </Field>
            )}
          </form.Field>

          <DialogFooter>
            <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
              取消
            </Button>
            <Button type="submit" disabled={isSubmitting}>
              {isSubmitting ? (
                <>
                  <Spinner />
                  创建中
                </>
              ) : (
                '创建并设计'
              )}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
