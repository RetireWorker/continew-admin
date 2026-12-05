import * as React from 'react'

import { FolderInput, FolderPlus, MoreHorizontal, Pencil, Plus, Trash2 } from 'lucide-react'

import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger
} from '@/components/ui/dropdown-menu'
import { Tree, TreeSkeleton, buildTreeIndex } from '@/components/ui/tree'
import { usePermission } from '@/hooks/use-permission'
import { useTreeExpansion } from '@/hooks/use-tree-expansion'
import { GOVIEW_PERMISSIONS, type GoviewCategoryBizType, type GoviewCategoryNode } from '@/lib/api/goview'
import { flattenGoviewCategoryTree, toGoviewCategoryFilterTreeData } from '@/lib/goview-category'

import { GoviewCategoryDeleteDialog } from './goview-category-delete-dialog'
import { GoviewCategoryFormDialog } from './goview-category-form-dialog'
import { GoviewCategoryMoveDialog } from './goview-category-move-dialog'

type CategoryDialog =
  | { readonly kind: 'create'; readonly parentId: string }
  | { readonly kind: 'rename'; readonly category: GoviewCategoryNode }
  | { readonly kind: 'move'; readonly category: GoviewCategoryNode }
  | { readonly kind: 'delete'; readonly category: GoviewCategoryNode }
  | null

interface GoviewCategoryNodeActionsProps {
  readonly category: GoviewCategoryNode
  readonly canCreate: boolean
  readonly canUpdate: boolean
  readonly canDelete: boolean
  readonly onAction: (dialog: Exclude<CategoryDialog, null>) => void
}

function GoviewCategoryNodeActions({
  category,
  canCreate,
  canUpdate,
  canDelete,
  onAction
}: GoviewCategoryNodeActionsProps) {
  const hasCreateOrUpdate = canCreate || canUpdate

  return (
    <span
      className="flex items-center"
      onClick={event => event.stopPropagation()}
      onKeyDown={event => event.stopPropagation()}
    >
      <DropdownMenu>
        <DropdownMenuTrigger
          render={<Button type="button" variant="ghost" size="icon-xs" aria-label="分类操作" title="分类操作" />}
        >
          <MoreHorizontal className="size-3.5" />
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" className="w-36">
          {canCreate ? (
            <DropdownMenuItem onClick={() => onAction({ kind: 'create', parentId: category.id })}>
              <FolderPlus />
              新建子分类
            </DropdownMenuItem>
          ) : null}
          {canUpdate ? (
            <DropdownMenuItem onClick={() => onAction({ kind: 'rename', category })}>
              <Pencil />
              重命名
            </DropdownMenuItem>
          ) : null}
          {canUpdate ? (
            <DropdownMenuItem onClick={() => onAction({ kind: 'move', category })}>
              <FolderInput />
              移动
            </DropdownMenuItem>
          ) : null}
          {hasCreateOrUpdate && canDelete ? <DropdownMenuSeparator /> : null}
          {canDelete ? (
            <DropdownMenuItem variant="destructive" onClick={() => onAction({ kind: 'delete', category })}>
              <Trash2 />
              删除
            </DropdownMenuItem>
          ) : null}
        </DropdownMenuContent>
      </DropdownMenu>
    </span>
  )
}

interface GoviewCategoryTreePanelProps {
  readonly bizType: GoviewCategoryBizType
  readonly categories: readonly GoviewCategoryNode[]
  readonly isPending: boolean
  readonly isError: boolean
  /** `all` 或分类 ID，始终是字符串；残留的 `0` 不匹配任何节点。 */
  readonly selectedKey: string
  readonly onSelect: (key: string) => void
  readonly onRetry: () => void
  readonly onCategoryRemoved?: (id: string) => void
}

/**
 * 报表列表与数据集管理共用的分类树。
 *
 * 面板本身不带卡片外观，作为列表页侧栏渲染时由 `ListPageCard` 提供外层卡片。
 *
 * 固定入口「全部」不参与过滤；分类节点按权限提供新建子分类、重命名、移动与删除。树数据由页面
 * 传入，两个页面因此与表单共用同一份分类查询缓存。
 */
export function GoviewCategoryTreePanel({
  bizType,
  categories,
  isPending,
  isError,
  selectedKey,
  onSelect,
  onRetry,
  onCategoryRemoved
}: GoviewCategoryTreePanelProps) {
  const { hasPermission } = usePermission()
  const canCreate = hasPermission(GOVIEW_PERMISSIONS.categoryCreate)
  const canUpdate = hasPermission(GOVIEW_PERMISSIONS.categoryUpdate)
  const canDelete = hasPermission(GOVIEW_PERMISSIONS.categoryDelete)
  const [dialog, setDialog] = React.useState<CategoryDialog>(null)

  const treeData = React.useMemo(() => {
    const nodes = toGoviewCategoryFilterTreeData(categories)

    if (!canCreate && !canUpdate && !canDelete) {
      return nodes
    }

    function withActions(list: typeof nodes): typeof nodes {
      return list.map(node =>
        node.data
          ? {
              ...node,
              subtitle: (
                <GoviewCategoryNodeActions
                  category={node.data}
                  canCreate={canCreate}
                  canUpdate={canUpdate}
                  canDelete={canDelete}
                  onAction={setDialog}
                />
              )
            }
          : node
      )
    }

    return withActions(nodes)
  }, [canCreate, canDelete, canUpdate, categories])

  const index = React.useMemo(() => buildTreeIndex(treeData, { cascade: false }), [treeData])
  // 固定入口永远没有子节点；只把分类 ID 交给展开状态，分类树异步到达后才能一次性展开。
  const categoryKeys = React.useMemo(() => flattenGoviewCategoryTree(categories).map(node => node.id), [categories])
  const { expandedKeys, setExpandedKeys } = useTreeExpansion({
    keys: categoryKeys,
    autoExpandOnLoad: true
  })

  const formDialog = dialog?.kind === 'create' || dialog?.kind === 'rename' ? dialog : null

  return (
    <div className="flex flex-col gap-2">
      <div className="flex min-h-8 items-center justify-between gap-2 px-1">
        <span className="text-sm font-medium">分类</span>
        {canCreate ? (
          <Button
            type="button"
            variant="ghost"
            size="sm"
            className="h-7 px-1.5 text-xs"
            onClick={() => setDialog({ kind: 'create', parentId: '0' })}
          >
            <Plus className="size-3.5" />
            新建分类
          </Button>
        ) : null}
      </div>

      {isError ? (
        <div className="flex items-center justify-between gap-2 rounded-md bg-destructive/5 px-2 py-1.5 text-xs text-destructive">
          <span>分类加载失败</span>
          <Button type="button" variant="ghost" size="sm" className="h-6 px-1.5 text-xs" onClick={onRetry}>
            重试
          </Button>
        </div>
      ) : null}

      {isPending ? (
        <TreeSkeleton rows={6} />
      ) : (
        <div className="max-h-[60vh] overflow-y-auto overscroll-contain">
          <Tree
            data={treeData}
            index={index}
            selectedKey={selectedKey}
            onSelect={key => onSelect(key)}
            expandedKeys={expandedKeys}
            onExpandedKeysChange={setExpandedKeys}
            emptyText="暂无分类"
            truncateLabels
            className="min-w-0"
          />
        </div>
      )}

      <GoviewCategoryFormDialog
        mode={formDialog?.kind === 'rename' ? 'rename' : 'create'}
        bizType={bizType}
        category={formDialog?.kind === 'rename' ? formDialog.category : null}
        defaultParentId={formDialog?.kind === 'create' ? formDialog.parentId : '0'}
        categories={categories}
        open={formDialog !== null}
        onClose={() => setDialog(null)}
      />

      <GoviewCategoryMoveDialog
        bizType={bizType}
        category={dialog?.kind === 'move' ? dialog.category : null}
        categories={categories}
        open={dialog?.kind === 'move'}
        onClose={() => setDialog(null)}
      />

      <GoviewCategoryDeleteDialog
        bizType={bizType}
        category={dialog?.kind === 'delete' ? dialog.category : null}
        open={dialog?.kind === 'delete'}
        onClose={() => setDialog(null)}
        onRemoved={onCategoryRemoved}
      />
    </div>
  )
}
