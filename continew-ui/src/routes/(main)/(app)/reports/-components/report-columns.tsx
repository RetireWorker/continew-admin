import type { ColumnDef } from '@tanstack/react-table'
import { Eye, Pen, RefreshCw, Rocket, Settings2, Trash2, Undo2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusBadge } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import type { GoviewProjectResp } from '@/lib/api/goview'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import type { DataTableFeatures } from '@/lib/data-table-features'

/** The row actions the table raises; the screen decides which of them the user may trigger. */
export type ReportAction = 'design' | 'edit' | 'preview' | 'publish' | 'republish' | 'unpublish' | 'delete'

type ReportPublishAction = Extract<ReportAction, 'publish' | 'republish' | 'unpublish'>

interface ReportPublishActionItem {
  readonly action: ReportPublishAction
  readonly label: string
}

/** Publish-state actions: an unpublished row can only publish, a published row can update or withdraw. */
export function getPublishActions(published: boolean): readonly ReportPublishActionItem[] {
  return published
    ? [
        { action: 'republish', label: '发布更新' },
        { action: 'unpublish', label: '取消发布' }
      ]
    : [{ action: 'publish', label: '发布' }]
}

interface ReportColumnOptions {
  /** Index of the first row on the current page, so 序号 stays continuous across pages. */
  readonly rowOffset: number
  readonly canDesign: boolean
  readonly canView: boolean
  readonly canPublish: boolean
  readonly canDelete: boolean
  /** Resolves the row's category id to a display name from the shared category tree. */
  readonly categoryName: (categoryId: string | null | undefined) => string
  /** One in-flight state change at a time, so a double click cannot send two publishes. */
  readonly isMutating: boolean
  readonly onAction: (action: ReportAction, project: GoviewProjectResp) => void
}

function isPublished(project: GoviewProjectResp) {
  return project.state === 1
}

function ReportStateCell({ project }: { project: GoviewProjectResp }) {
  const published = isPublished(project)
  const title = published ? `发布版本：${project.publishedVersion ?? '—'}` : '尚未发布，预览与分享不可用'

  return (
    <span title={title}>
      <StatusBadge tone={published ? 'success' : 'neutral'} label={published ? '已发布' : '未发布'} />
    </span>
  )
}

/**
 * Thumbnail the designer uploads; a missing image keeps the cell's height stable.
 *
 * It is an `<img>` rather than a link: `indexImage` is a stored string, and putting it in an `href`
 * would let a `javascript:` value execute on click. Opening the report is the 预览 action's job.
 */
function ThumbnailCell({ project }: { project: GoviewProjectResp }) {
  if (!project.indexImage) {
    return <span className="text-muted-foreground">{EMPTY_PLACEHOLDER}</span>
  }

  return (
    <span className="block size-14 overflow-hidden rounded-md border bg-muted" title={project.projectName}>
      <img src={project.indexImage} alt="" loading="lazy" className="size-full object-contain" />
    </span>
  )
}

type RowActionsProps = Omit<ReportColumnOptions, 'rowOffset' | 'categoryName'> & {
  readonly project: GoviewProjectResp
}

function RowActions({ project, canDesign, canView, canPublish, canDelete, isMutating, onAction }: RowActionsProps) {
  const published = isPublished(project)
  const hasGroup = canDesign || canView || canPublish
  const hasSecondary = canDelete

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu
        showMenu={hasGroup || hasSecondary}
        primary={
          canDesign ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label="设计"
              title="设计"
              onClick={() => onAction('design', project)}
            >
              <Pen />
            </Button>
          ) : null
        }
      >
        <DropdownMenuGroup>
          {canDesign ? (
            <DropdownMenuItem onClick={() => onAction('edit', project)}>
              <Settings2 />
              编辑信息
            </DropdownMenuItem>
          ) : null}
          {canView ? (
            <DropdownMenuItem
              // Preview reads the published snapshot, so an unpublished project has nothing to show.
              disabled={!published}
              title={published ? undefined : '尚未发布，无预览内容'}
              onClick={() => onAction('preview', project)}
            >
              <Eye />
              预览
            </DropdownMenuItem>
          ) : null}
          {canPublish
            ? getPublishActions(published).map(item => (
                <DropdownMenuItem
                  key={item.action}
                  disabled={isMutating}
                  onClick={() => onAction(item.action, project)}
                >
                  {item.action === 'unpublish' ? <Undo2 /> : item.action === 'republish' ? <RefreshCw /> : <Rocket />}
                  {item.label}
                </DropdownMenuItem>
              ))
            : null}
        </DropdownMenuGroup>
        {hasGroup && hasSecondary ? <DropdownMenuSeparator /> : null}
        {canDelete ? (
          <DropdownMenuItem variant="destructive" disabled={isMutating} onClick={() => onAction('delete', project)}>
            <Trash2 />
            删除
          </DropdownMenuItem>
        ) : null}
      </RowActionsMenu>
    </div>
  )
}

/** Builds the report table columns; `rowOffset` keeps the serial number continuous across pages. */
export function createReportColumns({ rowOffset, onAction, ...permissions }: ReportColumnOptions) {
  const columns: ColumnDef<DataTableFeatures, GoviewProjectResp>[] = [
    {
      id: 'index',
      header: '序号',
      enableHiding: false,
      cell: ({ row }) => <div className="tabular-nums">{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'projectName',
      header: '项目名称',
      cell: ({ row }) => <TextCell value={row.original.projectName} maxWidth="max-w-64" />
    },
    {
      id: 'categoryId',
      header: '分类',
      cell: ({ row }) => <TextCell value={permissions.categoryName(row.original.categoryId)} maxWidth="max-w-32" />
    },
    {
      id: 'state',
      header: '状态',
      cell: ({ row }) => <ReportStateCell project={row.original} />
    },
    {
      accessorKey: 'updateTime',
      header: '更新时间',
      cell: ({ row }) => <TextCell value={row.original.updateTime ?? row.original.createTime} />
    },
    {
      id: 'indexImage',
      header: '缩略图',
      cell: ({ row }) => <ThumbnailCell project={row.original} />
    }
  ]

  if (permissions.canDesign || permissions.canView || permissions.canPublish || permissions.canDelete) {
    columns.push({
      id: 'actions',
      header: () => <div className="text-center">操作</div>,
      enableHiding: false,
      cell: ({ row }) => (
        <RowActions
          project={row.original}
          canDesign={permissions.canDesign}
          canView={permissions.canView}
          canPublish={permissions.canPublish}
          canDelete={permissions.canDelete}
          isMutating={permissions.isMutating}
          onAction={onAction}
        />
      )
    })
  }

  return columns
}
