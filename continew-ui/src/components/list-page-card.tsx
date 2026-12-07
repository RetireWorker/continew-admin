import type { ReactNode } from 'react'

import { cn } from 'cn'

import { ListFilterRow } from '@/components/list-filter-row'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'

type FullscreenControls = ReturnType<typeof useFullscreenTransition>

interface ListPageCardProps {
  /** Omitted by a tab whose page already renders its own title. */
  readonly title?: string
  readonly description?: string
  /** A filter tree or summary panel; it gets its own card left of the list, or above it below `lg`. */
  readonly sidebar?: ReactNode
  /** Search and filter controls, on the left of the row above the table. */
  readonly filters?: ReactNode
  /** Toolbar actions, on the right of the same row. */
  readonly actions?: ReactNode
  readonly fullscreen: FullscreenControls
  readonly children: ReactNode
}

/**
 * The list card every list screen shares: an optional title row, the filter and toolbar row above
 * the table, and the fullscreen spacer that keeps the page height stable while the table expands.
 *
 * A `sidebar` turns the page into two columns from `lg` up. The sidebar and the list each keep
 * their own card so the category tree does not read as part of the list; below `lg` they stack.
 */
export function ListPageCard({
  title,
  description,
  sidebar,
  filters,
  actions,
  fullscreen,
  children
}: ListPageCardProps) {
  const listCard = (
    <Card className={cn('pb-0', sidebar && 'min-w-0 flex-1')}>
      {title ? (
        <CardHeader>
          <CardTitle className="text-xl">{title}</CardTitle>
          <CardDescription>{description}</CardDescription>
        </CardHeader>
      ) : null}

      <CardContent className="flex flex-col gap-4 px-0">
        {fullscreen.isFullscreen ? (
          <div ref={fullscreen.spacerRef} style={{ height: fullscreen.reservedHeight }} />
        ) : null}

        <div className="flex min-w-0 flex-col gap-4">
          <div
            ref={fullscreen.fullscreenRef}
            className={cn(
              'flex min-w-0 flex-1 flex-col gap-4',
              fullscreen.isFullscreen && 'bg-background [--table-surface:var(--background)]'
            )}
          >
            <ListFilterRow filters={filters} actions={actions} />

            {children}
          </div>
        </div>
      </CardContent>
    </Card>
  )

  if (!sidebar) {
    return listCard
  }

  return (
    <div className="flex min-w-0 flex-col gap-4 lg:flex-row lg:items-start">
      <aside className="min-w-0 lg:w-60 lg:shrink-0">
        <Card className="px-(--card-spacing)">{sidebar}</Card>
      </aside>
      {listCard}
    </div>
  )
}
