import * as React from 'react'

import { TreeSelect } from '@/components/ui/tree-select'
import { useGoviewCategories } from '@/hooks/use-goview-categories'
import type { GoviewCategoryBizType } from '@/lib/api/goview'
import { toGoviewCategoryPickerData } from '@/lib/goview-category'

interface GoviewCategoryTreeSelectProps {
  readonly id?: string
  readonly bizType: GoviewCategoryBizType
  /** 空字符串或 `"0"` 都表示未分类。 */
  readonly value: string
  readonly onChange: (value: string) => void
  readonly disabled?: boolean
  readonly invalid?: boolean
}

/**
 * 分类选择器：可清空为未分类，只展示当前业务类型的分类。
 *
 * 值始终以字符串传递；雪花分类 ID 不经过 `Number`，避免表单回显与提交时丢精度。
 */
export function GoviewCategoryTreeSelect({
  id,
  bizType,
  value,
  onChange,
  disabled = false,
  invalid = false
}: GoviewCategoryTreeSelectProps) {
  const { query, categories } = useGoviewCategories(bizType)
  const treeData = React.useMemo(() => toGoviewCategoryPickerData(categories), [categories])
  const selectedValue = value && value !== '0' ? value : null

  return (
    <TreeSelect
      id={id}
      data={treeData}
      value={selectedValue}
      onChange={nextValue => onChange(nextValue ? String(nextValue) : '')}
      loading={query.isPending}
      disabled={disabled || query.isError}
      invalid={invalid}
      placeholder={query.isPending ? '分类加载中' : query.isError ? '分类加载失败' : '未分类（可留空）'}
      searchPlaceholder="搜索分类"
      emptyText="暂无分类"
      showAllOption
      allOptionLabel="未分类"
      showPathInTrigger
      placeholderColor="muted"
    />
  )
}
