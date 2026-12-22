import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'

import { FolderTree } from 'lucide-react'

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
import { Field, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { Textarea } from '@/components/ui/textarea'
import { toast } from '@/components/ui/toast'
import {
  createEtlJobCategory,
  etlKeys,
  getEtlJobCategory,
  updateEtlJobCategory,
  type DisEnableStatus
} from '@/lib/api/etl'

const formSchema = z.object({
  name: z.string().trim().min(1, '请输入分类名称').max(100, '分类名称长度不能超过 100 个字符'),
  code: z.string().trim().min(1, '请输入分类编码').max(64, '分类编码长度不能超过 64 个字符'),
  sort: z.string().refine(value => /^\d+$/.test(value) && Number(value) <= 9999, '排序需为 0-9999 的整数'),
  status: z.number().int().min(1).max(2),
  remark: z.string().trim().max(255, '备注长度不能超过 255 个字符')
})

type FormValues = z.infer<typeof formSchema>

const EMPTY_FORM: FormValues = { name: '', code: '', sort: '1', status: 1, remark: '' }

interface EtlCategoryFormDialogProps {
  /** 修改的分类 ID；`null` 表示新增。 */
  readonly categoryId: string | null
  readonly open: boolean
  readonly onClose: () => void
}

/** 新增/修改任务分类；校验与源表单一致（名称、编码必填，排序 0-9999）。 */
export function EtlCategoryFormDialog({ categoryId, open, onClose }: EtlCategoryFormDialogProps) {
  const isEdit = categoryId !== null
  const queryClient = useQueryClient()
  const [values, setValues] = React.useState<FormValues>(EMPTY_FORM)
  const [errors, setErrors] = React.useState<Partial<Record<keyof FormValues, string>>>({})

  const detail = useQuery({
    queryKey: etlKeys.categoryDetail(categoryId),
    queryFn: () => getEtlJobCategory(categoryId as string),
    enabled: open && isEdit
  })

  React.useEffect(() => {
    if (!open) {
      setValues(EMPTY_FORM)
      setErrors({})
    }
  }, [open])

  React.useEffect(() => {
    if (open && detail.data) {
      setValues({
        name: detail.data.name,
        code: detail.data.code,
        sort: String(detail.data.sort ?? 0),
        status: detail.data.status,
        remark: detail.data.remark ?? ''
      })
      setErrors({})
    }
  }, [detail.data, open])

  const mutation = useMutation({
    mutationFn: async (payload: FormValues) => {
      const body = {
        name: payload.name.trim(),
        code: payload.code.trim(),
        sort: Number(payload.sort),
        status: payload.status as DisEnableStatus,
        remark: payload.remark.trim() || undefined
      }
      if (isEdit) {
        await updateEtlJobCategory(categoryId, body)
        return
      }
      await createEtlJobCategory(body)
    },
    onSuccess: () => {
      onClose()
      void queryClient.invalidateQueries({ queryKey: etlKeys.categoryLists() })
      void queryClient.invalidateQueries({ queryKey: etlKeys.categoryOptions() })
      toast.add({ title: isEdit ? '修改成功' : '新增成功', type: 'success' })
    }
  })

  const handleSubmit = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const parsed = formSchema.safeParse(values)
    if (!parsed.success) {
      const next: Partial<Record<keyof FormValues, string>> = {}
      for (const issue of parsed.error.issues) {
        const key = issue.path[0] as keyof FormValues
        next[key] ??= issue.message
      }
      setErrors(next)
      return
    }
    setErrors({})
    mutation.mutate(parsed.data)
  }

  return (
    <Dialog open={open} onOpenChange={next => (!next && !mutation.isPending ? onClose() : undefined)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <FolderTree className="size-4" />
            {isEdit ? '修改任务分类' : '新增任务分类'}
          </DialogTitle>
          <DialogDescription>分类用于任务列表筛选，同一分类下的任务共享归类。</DialogDescription>
        </DialogHeader>

        <form onSubmit={handleSubmit} noValidate>
          <FieldGroup>
            <Field data-invalid={Boolean(errors.name)}>
              <FieldLabel htmlFor="etl-category-name">
                分类名称
                <RequiredMark />
              </FieldLabel>
              <Input
                id="etl-category-name"
                value={values.name}
                maxLength={100}
                placeholder="请输入分类名称"
                onChange={event => setValues(current => ({ ...current, name: event.target.value }))}
              />
              {errors.name ? <FieldError>{errors.name}</FieldError> : null}
            </Field>
            <Field data-invalid={Boolean(errors.code)}>
              <FieldLabel htmlFor="etl-category-code">
                分类编码
                <RequiredMark />
              </FieldLabel>
              <Input
                id="etl-category-code"
                value={values.code}
                maxLength={64}
                placeholder="请输入分类编码"
                className="font-mono"
                onChange={event => setValues(current => ({ ...current, code: event.target.value }))}
              />
              {errors.code ? <FieldError>{errors.code}</FieldError> : null}
            </Field>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field data-invalid={Boolean(errors.sort)}>
                <FieldLabel htmlFor="etl-category-sort">排序</FieldLabel>
                <Input
                  id="etl-category-sort"
                  inputMode="numeric"
                  value={values.sort}
                  onChange={event => setValues(current => ({ ...current, sort: event.target.value }))}
                />
                {errors.sort ? <FieldError>{errors.sort}</FieldError> : null}
              </Field>
              <Field>
                <FieldLabel htmlFor="etl-category-status">状态</FieldLabel>
                <div className="flex h-8 items-center gap-2">
                  <Switch
                    id="etl-category-status"
                    checked={values.status === 1}
                    onCheckedChange={checked => setValues(current => ({ ...current, status: checked ? 1 : 2 }))}
                  />
                  <span className="text-sm text-muted-foreground">{values.status === 1 ? '启用' : '禁用'}</span>
                </div>
              </Field>
            </div>
            <Field data-invalid={Boolean(errors.remark)}>
              <FieldLabel htmlFor="etl-category-remark">备注</FieldLabel>
              <Textarea
                id="etl-category-remark"
                value={values.remark}
                maxLength={255}
                rows={3}
                placeholder="可选"
                onChange={event => setValues(current => ({ ...current, remark: event.target.value }))}
              />
              {errors.remark ? <FieldError>{errors.remark}</FieldError> : null}
            </Field>
          </FieldGroup>

          <DialogFooter className="mt-4">
            <Button type="button" variant="outline" onClick={onClose} disabled={mutation.isPending}>
              取消
            </Button>
            <Button type="submit" disabled={mutation.isPending || (isEdit && detail.isPending)}>
              {mutation.isPending ? <Spinner /> : null}
              {isEdit ? '保存' : '新增'}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
