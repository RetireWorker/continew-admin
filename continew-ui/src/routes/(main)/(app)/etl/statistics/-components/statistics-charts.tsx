import { Bar, BarChart, CartesianGrid, Cell, Pie, PieChart, XAxis, YAxis } from 'recharts'

import { type ChartConfig, ChartContainer, ChartTooltip, ChartTooltipContent } from '@/components/ui/chart'
import type { StatisticsOverview, StatisticsTrendItem } from '@/lib/api/etl'

const STATUS_COLORS = {
  success: '#00b42a',
  failed: '#f53f3f',
  running: '#165dff',
  other: '#86909c'
} as const

const trendConfig = {
  success: { label: '成功', color: STATUS_COLORS.success },
  failed: { label: '失败', color: STATUS_COLORS.failed }
} satisfies ChartConfig

/** 实例状态分布环形图：成功 / 失败 / 运行中 / 其他。 */
export function StatusPieChart({ overview }: { readonly overview: StatisticsOverview }) {
  const other = Math.max(0, overview.total - overview.successCount - overview.failedCount - overview.runningCount)
  const data = [
    { name: '成功', value: overview.successCount, color: STATUS_COLORS.success },
    { name: '失败', value: overview.failedCount, color: STATUS_COLORS.failed },
    { name: '运行中', value: overview.runningCount, color: STATUS_COLORS.running },
    { name: '其他', value: other, color: STATUS_COLORS.other }
  ].filter(item => item.value > 0)

  const config: ChartConfig = Object.fromEntries(
    data.map((item, index) => [`item-${index}`, { label: item.name, color: item.color }])
  )

  return (
    <div className="flex flex-col">
      <ChartContainer config={config} debounce={220} className="aspect-auto h-60 w-full">
        <PieChart>
          <ChartTooltip
            content={<ChartTooltipContent nameKey="name" formatter={value => `${value}`} className="min-w-0" />}
          />
          <Pie data={data} dataKey="value" nameKey="name" innerRadius={56} outerRadius={92} paddingAngle={2}>
            {data.map(item => (
              <Cell key={item.name} fill={item.color} />
            ))}
          </Pie>
        </PieChart>
      </ChartContainer>
      <div className="mt-2 flex flex-wrap justify-center gap-x-4 gap-y-1">
        {data.map(item => (
          <div key={item.name} className="flex items-center gap-1.5 text-xs text-muted-foreground">
            <span className="size-2 shrink-0 rounded-[2px]" style={{ backgroundColor: item.color }} />
            <span>
              {item.name}：{item.value}
            </span>
          </div>
        ))}
      </div>
    </div>
  )
}

/** 最近 7 天执行趋势堆叠柱状图（成功 + 失败）。 */
export function TrendBarChart({ data }: { readonly data: StatisticsTrendItem[] }) {
  return (
    <ChartContainer config={trendConfig} debounce={220} className="aspect-auto h-60 w-full">
      <BarChart accessibilityLayer data={data} margin={{ left: 4, right: 12, top: 8, bottom: 0 }}>
        <CartesianGrid vertical={false} strokeOpacity={0.5} />
        <XAxis
          dataKey="date"
          tickLine={false}
          axisLine={false}
          tickMargin={8}
          tickFormatter={(value: string) => value.slice(5)}
        />
        <YAxis type="number" allowDecimals={false} tickLine={false} axisLine={false} width={28} />
        <ChartTooltip content={<ChartTooltipContent labelKey="date" />} />
        <Bar dataKey="success" stackId="total" fill="var(--color-success)" radius={[0, 0, 0, 0]} />
        <Bar dataKey="failed" stackId="total" fill="var(--color-failed)" radius={[4, 4, 0, 0]} />
      </BarChart>
    </ChartContainer>
  )
}
