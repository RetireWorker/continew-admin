import {
  Combobox,
  ComboboxContent,
  ComboboxEmpty,
  ComboboxInput,
  ComboboxItem,
  ComboboxList
} from '@/components/ui/combobox'
import { cn } from 'cn'

export interface DatasourceOption {
  readonly value: string
  readonly label: string
}

interface DatasourceSelectProps {
  readonly options: DatasourceOption[]
  /** Selected datasource id as a string; `undefined` clears the field. */
  readonly value: string | undefined
  readonly onChange: (value: string | undefined) => void
  readonly placeholder: string
  readonly disabled?: boolean
  readonly className?: string
}

/**
 * Searchable single-select over the enabled ETL datasources.
 *
 * The shared `Select` cannot filter its own options, so this reuses the combobox primitive the
 * role picker already uses, letting a long datasource list stay searchable without a second UI
 * library.
 */
export function DatasourceSelect({
  options,
  value,
  onChange,
  placeholder,
  disabled = false,
  className
}: DatasourceSelectProps) {
  const selected = options.find(option => option.value === value) ?? null

  return (
    <Combobox
      items={options}
      value={selected}
      onValueChange={next => onChange(next ? next.value : undefined)}
      itemToStringLabel={option => option.label}
      disabled={disabled}
    >
      <ComboboxInput placeholder={placeholder} showClear disabled={disabled} className={cn('w-full', className)} />
      <ComboboxContent>
        <ComboboxEmpty>暂无数据源</ComboboxEmpty>
        <ComboboxList>
          {(option: DatasourceOption) => (
            <ComboboxItem key={option.value} value={option}>
              {option.label}
            </ComboboxItem>
          )}
        </ComboboxList>
      </ComboboxContent>
    </Combobox>
  )
}
