import { describe, expect, it } from 'vitest'

import { buildThemeBootScript } from '@/scripts/theme-boot-script'

describe('theme boot script', () => {
  it('resolves the palette from the saved theme only', () => {
    const script = buildThemeBootScript()

    expect(script).not.toContain('/reports/design')
    expect(script).not.toContain('darkRoutePaths')
    expect(script).toContain('root.classList.toggle("dark", resolvedMode === "dark");')
    expect(script).toContain('root.style.colorScheme = resolvedMode;')
  })
})
