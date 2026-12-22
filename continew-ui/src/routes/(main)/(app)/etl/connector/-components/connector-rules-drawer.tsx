import { useQuery } from '@tanstack/react-query'
import { Blocks } from 'lucide-react'

import { EntityDrawer } from '@/components/entity-drawer'
import { StatusBadge } from '@/components/status-cell'
import { Badge } from '@/components/ui/badge'
import { ScrollArea } from '@/components/ui/scroll-area'
import { Spinner } from '@/components/ui/spinner'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { etlKeys, queryConnectorRules, type ConnectorOptionRule } from '@/lib/api/etl'

interface ConnectorRulesDrawerProps {
  readonly target: { pluginType: string; pluginName: string } | null
  readonly open: boolean
  readonly onClose: () => void
}

/** 连接器可选规则抽屉：回源引擎拉取参数的字段/类型/必填/默认值/可选项。 */
export function ConnectorRulesDrawer({ target, open, onClose }: ConnectorRulesDrawerProps) {
  const rules = useQuery({
    queryKey: etlKeys.connectorRules(target?.pluginType ?? '', target?.pluginName ?? ''),
    queryFn: () => queryConnectorRules(target!.pluginType, target!.pluginName),
    enabled: open && target !== null
  })

  const ruleList = (rules.data?.optionRules ?? []).filter((item): item is ConnectorOptionRule => Boolean(item?.field))

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={target ? `连接器规则 - ${target.pluginName}` : '连接器规则'}
      icon={<Blocks className="size-4" />}
      width={48}
    >
      <ScrollArea className="min-h-0 flex-1">
        <div className="space-y-3 p-4">
          {rules.data?.versionTag ? (
            <div className="flex items-center gap-2 text-sm">
              <span className="text-muted-foreground">版本标识：</span>
              <Badge variant="outline">{rules.data.versionTag}</Badge>
            </div>
          ) : null}

          {rules.isPending ? (
            <div className="flex items-center justify-center py-10 text-muted-foreground">
              <Spinner />
            </div>
          ) : ruleList.length > 0 ? (
            <div className="overflow-auto rounded-md border">
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead className="w-40">参数名</TableHead>
                    <TableHead className="w-24 text-center">类型</TableHead>
                    <TableHead className="w-20 text-center">必填</TableHead>
                    <TableHead>默认值</TableHead>
                    <TableHead>可选项</TableHead>
                    <TableHead>说明</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {ruleList.map((rule, index) => (
                    <TableRow key={`${rule.field}-${index}`}>
                      <TableCell className="font-mono text-xs">{rule.field}</TableCell>
                      <TableCell className="text-center">
                        <Badge variant="outline">{rule.type || 'input'}</Badge>
                      </TableCell>
                      <TableCell className="text-center">
                        <StatusBadge
                          tone={rule.required ? 'danger' : 'neutral'}
                          label={rule.required ? '必填' : '可选'}
                        />
                      </TableCell>
                      <TableCell className="max-w-40 truncate" title={formatValue(rule.defaultValue)}>
                        {formatValue(rule.defaultValue)}
                      </TableCell>
                      <TableCell className="max-w-48 truncate" title={formatOptions(rule.options)}>
                        {formatOptions(rule.options)}
                      </TableCell>
                      <TableCell className="max-w-56 truncate" title={rule.description}>
                        {rule.description || '-'}
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </div>
          ) : (
            <p className="py-10 text-center text-sm text-muted-foreground">未查询到该连接器的可选规则</p>
          )}
        </div>
      </ScrollArea>
    </EntityDrawer>
  )
}

function formatValue(value: unknown): string {
  if (value === null || value === undefined || value === '') return '-'
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}

function formatOptions(options?: { label: string; value: unknown }[]): string {
  if (!options || options.length === 0) return '-'
  return options.map(item => `${item.label}(${item.value})`).join('、')
}
