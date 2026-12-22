import { Badge } from '@/components/ui/badge'

/** SQL 语句类型 → 徽标配色，与源界面的 tag 颜色语义对齐。 */
const SQL_TYPE_CLASSES: Record<string, string> = {
  SELECT: 'border-status-info/20 bg-status-info/10 text-status-info-foreground',
  INSERT: 'border-status-success/20 bg-status-success/10 text-status-success-foreground',
  UPDATE: 'border-status-caution/20 bg-status-caution/10 text-status-caution-foreground',
  DELETE: 'border-destructive/20 bg-destructive/10 text-destructive',
  CREATE: 'border-primary/20 bg-primary/10 text-primary',
  ALTER: 'border-primary/20 bg-primary/10 text-primary',
  DROP: 'border-destructive/20 bg-destructive/10 text-destructive'
}

/** 渲染 SQL 类型徽标；未知类型退回描边灰。 */
export function SqlTypeBadge({ sqlType }: { readonly sqlType: string }) {
  return (
    <Badge variant="outline" className={SQL_TYPE_CLASSES[sqlType] ?? 'text-muted-foreground'}>
      {sqlType || '-'}
    </Badge>
  )
}
