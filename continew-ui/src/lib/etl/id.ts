/**
 * 把下拉/筛选中选到的 ID 原样保留为字符串。
 *
 * 后端主键是 CosID 雪花（按当前时间戳约 9.2×10¹⁷，远超 `Number.MAX_SAFE_INTEGER`），
 * 只要经过一次 `Number` 就会被舍入：控件回显与选项精确值不相等，请求也会带上错误的 ID。
 * 这里只做空值归一，不做数值转换。
 */
export function toIdValue(value: string | null | undefined): string | undefined {
  const trimmed = value?.trim()
  return trimmed ? trimmed : undefined
}
