import { Database, Send, Shuffle } from 'lucide-react'
import { Handle, Position, type NodeProps } from '@xyflow/react'

import { cn } from 'cn'

const KIND_META: Record<string, { icon: typeof Database; className: string }> = {
  SOURCE: { icon: Database, className: 'border-status-info/40 bg-status-info/5' },
  TRANSFORM: { icon: Shuffle, className: 'border-status-success/40 bg-status-success/5' },
  SINK: { icon: Send, className: 'border-status-caution/40 bg-status-caution/5' }
}

/** 画布节点：按 kind 渲染图标与色带，源/转换/汇各带对应连接点。 */
export function DagNode({ data, selected }: NodeProps) {
  const record = data as Record<string, unknown>
  const kind = String(record.kind ?? '')
  const meta = KIND_META[kind] ?? KIND_META.SOURCE
  const Icon = meta.icon
  const label = String(record.label ?? record.pluginName ?? '')
  const pluginName = String(record.pluginName ?? '')

  return (
    <div
      className={cn(
        'min-w-36 rounded-md border-2 bg-background px-3 py-2 text-xs shadow-sm',
        meta.className,
        selected && 'ring-2 ring-primary'
      )}
    >
      {kind !== 'SOURCE' ? <Handle type="target" position={Position.Left} /> : null}
      <div className="flex items-center gap-2">
        <Icon className="size-4 shrink-0" />
        <div className="flex min-w-0 flex-col">
          <span className="truncate font-medium">{label || pluginName}</span>
          <span className="truncate font-mono text-[10px] text-muted-foreground">{pluginName}</span>
        </div>
      </div>
      {kind !== 'SINK' ? <Handle type="source" position={Position.Right} /> : null}
    </div>
  )
}
