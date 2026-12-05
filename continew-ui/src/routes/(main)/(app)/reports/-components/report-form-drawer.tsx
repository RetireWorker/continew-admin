import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { Settings2 } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { RequiredMark } from '@/components/required-mark'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldDescription, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { goviewKeys, updateGoviewProject, type GoviewProjectResp, type GoviewProjectUpdateReq } from '@/lib/api/goview'

import { GoviewCategoryTreeSelect } from './goview-category-tree-select'

const formSchema = z.object({
  projectName: z.string().trim().min(1, '请输入报表名称').max(100, '报表名称长度不能超过 100 个字符'),
  categoryId: z.string()
})

type FormValues = z.infer<typeof formSchema>

/** 报表列表行是唯一数据源；分类统一按字符串回传，空值写成 `"0"` 表示清空为未分类。 */
function toFormValues(project: GoviewProjectResp | null): FormValues {
  return {
    projectName: project?.projectName ?? '',
    categoryId: project?.categoryId ?? ''
  }
}

/** 表单值 → `PUT /goview/admin/projects/{id}` 请求体；导出以便单测锁定字符串分类 ID。 */
export function toGoviewProjectUpdateReq(values: FormValues): GoviewProjectUpdateReq {
  return {
    projectName: values.projectName.trim(),
    categoryId: values.categoryId || '0'
  }
}

interface ReportFormDrawerProps {
  readonly project: GoviewProjectResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * 编辑报表名称与分类。
 *
 * 报表的创建仍发生在 GoView 设计器内（宿主没有创建项目接口），因此这里只处理已有报表；
 * 后端保存成功后刷新列表，分类名与行数据一起回显。
 */
export function ReportFormDrawer({ project, open, onClose }: ReportFormDrawerProps) {
  const queryClient = useQueryClient()
  const formRef = React.useRef<HTMLFormElement>(null)

  const form = useForm({
    defaultValues: toFormValues(project),
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      if (!project) {
        return
      }

      try {
        await updateGoviewProject(project.id, toGoviewProjectUpdateReq(value))
      } catch {
        // The HTTP layer already shows the backend message verbatim; keep the drawer open.
        return
      }

      onClose()
      void queryClient.invalidateQueries({ queryKey: goviewKeys.lists() })
      toast.add({ title: '修改报表成功', type: 'success' })
    }
  })

  useFillFormOnce({
    open,
    isEdit: project !== null,
    entityKey: project?.id,
    record: project ?? undefined,
    buildValues: ({ isEdit, record }) => toFormValues(isEdit ? (record ?? null) : null),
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
    <EntityDrawer
      open={open}
      onClose={onClose}
      title="编辑报表"
      icon={<Settings2 className="size-4" />}
      width={30}
      canClose={() => !isSubmitting}
    >
      <form
        ref={formRef}
        noValidate
        className="flex min-h-0 flex-1 flex-col"
        onSubmit={event => {
          event.preventDefault()
          void submit()
        }}
      >
        <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
          <div className="flex flex-col gap-4">
            <form.Field name="projectName" validators={{ onDynamic: formSchema.shape.projectName }}>
              {field => {
                const invalid = field.state.meta.errors.length > 0

                return (
                  <Field className="gap-1.5" data-invalid={invalid}>
                    <FieldLabel htmlFor="report-project-name">
                      报表名称
                      <RequiredMark />
                    </FieldLabel>
                    <Input
                      id="report-project-name"
                      name="projectName"
                      value={field.state.value}
                      maxLength={100}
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
                  <FieldLabel htmlFor="report-category">分类</FieldLabel>
                  <GoviewCategoryTreeSelect
                    id="report-category"
                    bizType="report"
                    value={field.state.value}
                    onChange={field.handleChange}
                    disabled={isSubmitting}
                  />
                  <FieldDescription>清空或选择「未分类」后保存，报表不再归入任何分类</FieldDescription>
                </Field>
              )}
            </form.Field>

            {project ? (
              <Field className="gap-1.5">
                <FieldLabel>报表 ID</FieldLabel>
                <p className="font-mono text-xs break-all text-muted-foreground">{project.id}</p>
              </Field>
            ) : null}
          </div>
        </div>

        <DrawerFooter>
          <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
            取消
          </Button>
          <Button type="submit" disabled={isSubmitting || !project}>
            {isSubmitting ? (
              <>
                <Spinner />
                保存中
              </>
            ) : (
              '保存'
            )}
          </Button>
        </DrawerFooter>
      </form>
    </EntityDrawer>
  )
}
