import { Plus, Trash2 } from 'lucide-react'

import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Textarea } from '@/components/ui/textarea'
import type { TransformRuleItem } from '@/lib/api/etl'

interface TransformRulesEditorProps {
  readonly value: string
  readonly onChange: (json: string) => void
}

function parseRules(json: string): TransformRuleItem[] {
  if (!json.trim()) return []
  try {
    const parsed = JSON.parse(json) as TransformRuleItem[]
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

/** 转换规则编辑（Filter 字段条件 / Sql 语句）；输出到 `transformConfigJson`。 */
export function TransformRulesEditor({ value, onChange }: TransformRulesEditorProps) {
  const rules = parseRules(value)

  const emit = (next: TransformRuleItem[]) => {
    const valid = next.filter(rule => {
      if (rule.pluginName === 'Filter') return Object.keys(rule.config.fields).length > 0
      return rule.config.query.trim().length > 0
    })
    onChange(valid.length > 0 ? JSON.stringify(valid) : '')
  }

  const addRule = (pluginName: 'Filter' | 'Sql') => {
    if (pluginName === 'Filter') {
      emit([...rules, { pluginName: 'Filter', config: { fields: {} } }])
      return
    }
    emit([...rules, { pluginName: 'Sql', config: { query: '' } }])
  }

  return (
    <div className="space-y-2">
      <div className="flex items-center gap-2">
        <Button type="button" variant="outline" size="sm" className="gap-1" onClick={() => addRule('Filter')}>
          <Plus />
          添加 Filter
        </Button>
        <Button type="button" variant="outline" size="sm" className="gap-1" onClick={() => addRule('Sql')}>
          <Plus />
          添加 Sql
        </Button>
        <span className="text-xs text-muted-foreground">共 {rules.length} 条规则</span>
      </div>

      {rules.length === 0 ? (
        <p className="py-2 text-center text-sm text-muted-foreground">暂无转换规则</p>
      ) : (
        <div className="space-y-2">
          {rules.map((rule, index) => (
            <div key={index} className="space-y-2 rounded-md border p-3">
              <div className="flex items-center justify-between">
                <span className="text-sm font-medium">{rule.pluginName}</span>
                <Button
                  type="button"
                  variant="ghost"
                  size="icon-sm"
                  aria-label="删除规则"
                  onClick={() => emit(rules.filter((_r, i) => i !== index))}
                >
                  <Trash2 className="text-destructive" />
                </Button>
              </div>
              {rule.pluginName === 'Filter' ? (
                <FilterFields
                  fields={rule.config.fields}
                  onChange={fields => {
                    const next = rules.map((item, i) =>
                      i === index ? ({ pluginName: 'Filter', config: { fields } } as TransformRuleItem) : item
                    )
                    emit(next)
                  }}
                />
              ) : (
                <Textarea
                  value={rule.config.query}
                  rows={3}
                  className="font-mono text-xs"
                  placeholder="SELECT id, name, age * 12 AS age_months FROM source"
                  onChange={event => {
                    const next = rules.map((item, i) =>
                      i === index
                        ? ({ pluginName: 'Sql', config: { query: event.target.value } } as TransformRuleItem)
                        : item
                    )
                    emit(next)
                  }}
                />
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

function FilterFields({
  fields,
  onChange
}: {
  readonly fields: Record<string, string>
  readonly onChange: (fields: Record<string, string>) => void
}) {
  const entries = Object.entries(fields)
  return (
    <div className="space-y-2">
      {entries.map(([key, condition]) => (
        <div key={key} className="flex items-center gap-2">
          <Input value={key} readOnly className="h-8 w-32 font-mono text-xs" />
          <Input
            value={condition}
            placeholder="条件（如 > 18）"
            className="h-8 flex-1 text-xs"
            onChange={event => onChange({ ...fields, [key]: event.target.value })}
          />
          <Button
            type="button"
            variant="ghost"
            size="icon-sm"
            aria-label="删除字段"
            onClick={() => {
              const next = { ...fields }
              delete next[key]
              onChange(next)
            }}
          >
            <Trash2 className="text-destructive" />
          </Button>
        </div>
      ))}
      <Button
        type="button"
        variant="outline"
        size="sm"
        className="gap-1"
        onClick={() => onChange({ ...fields, [`field_${entries.length + 1}`]: '' })}
      >
        <Plus />
        添加字段
      </Button>
    </div>
  )
}
