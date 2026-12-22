import { Field, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import type { ConnectorOptionRule } from '@/lib/api/etl'

interface DynamicRuleFormProps {
  readonly rules: readonly ConnectorOptionRule[]
  readonly values: Record<string, unknown>
  readonly onChange: (field: string, value: unknown) => void
  readonly idPrefix: string
}

/**
 * 根据 SeaTunnel 引擎返回的 OptionRule 动态渲染连接器参数；JDBC 家族连接信息来自数据源，
 * 其余业务参数（如 Kafka topic）按规则类型渲染。
 */
export function DynamicRuleForm({ rules, values, onChange, idPrefix }: DynamicRuleFormProps) {
  if (rules.length === 0) {
    return <p className="py-2 text-center text-sm text-muted-foreground">暂无可用参数</p>
  }

  return (
    <div className="grid gap-3 sm:grid-cols-2">
      {rules.map(rule => {
        const id = `${idPrefix}-${rule.field}`
        const label = rule.description || rule.field
        const value = values[rule.field]

        if (rule.type === 'boolean') {
          return (
            <label key={rule.field} className="flex items-center gap-2 text-sm sm:col-span-2">
              <input
                type="checkbox"
                checked={value === true}
                onChange={event => onChange(rule.field, event.target.checked)}
              />
              {label}
            </label>
          )
        }

        if (rule.type === 'select' && rule.options && rule.options.length > 0) {
          const items = rule.options.map(option => ({ value: String(option.value), label: option.label }))
          return (
            <Field key={rule.field}>
              <FieldLabel htmlFor={id}>{label}</FieldLabel>
              <Select
                items={items}
                value={value === undefined || value === null ? '' : String(value)}
                onValueChange={next => onChange(rule.field, next)}
              >
                <SelectTrigger id={id} className="w-full">
                  <SelectValue placeholder={`请选择 ${label}`} />
                </SelectTrigger>
                <SelectContent>
                  <SelectGroup>
                    {rule.options.map(option => (
                      <SelectItem key={String(option.value)} value={String(option.value)}>
                        {option.label}
                      </SelectItem>
                    ))}
                  </SelectGroup>
                </SelectContent>
              </Select>
            </Field>
          )
        }

        const isNumber = rule.type === 'number'
        return (
          <Field key={rule.field}>
            <FieldLabel htmlFor={id}>{label}</FieldLabel>
            <Input
              id={id}
              type={rule.type === 'password' ? 'password' : isNumber ? 'number' : 'text'}
              inputMode={isNumber ? 'decimal' : undefined}
              value={value === undefined || value === null ? '' : String(value)}
              placeholder={rule.description || rule.field}
              autoComplete="off"
              onChange={event => onChange(rule.field, isNumber ? Number(event.target.value) : event.target.value)}
            />
          </Field>
        )
      })}
    </div>
  )
}
