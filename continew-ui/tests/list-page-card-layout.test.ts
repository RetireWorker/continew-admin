import { createElement, createRef } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'

import { ListPageCard } from '@/components/list-page-card'

const fullscreen = {
  isFullscreen: false,
  reservedHeight: 0,
  fullscreenRef: createRef<HTMLDivElement>(),
  spacerRef: createRef<HTMLDivElement>(),
  toggleFullscreen: () => {},
  closeFullscreen: () => {}
}

describe('ListPageCard layout', () => {
  it('renders a sidebar page as two sibling cards with the list outside the aside', () => {
    const markup = renderToStaticMarkup(
      createElement(
        ListPageCard,
        {
          title: '数据集管理',
          sidebar: createElement('div', null, '分类树内容'),
          fullscreen
        },
        createElement('div', null, '表格内容')
      )
    )

    expect(markup.match(/data-slot="card"/g)).toHaveLength(2)

    const aside = /<aside[^>]*>([\s\S]*?)<\/aside>/.exec(markup)
    expect(aside).not.toBeNull()
    expect(aside![1]).toContain('data-slot="card"')
    expect(aside![1]).toContain('分类树内容')
    expect(aside![1]).not.toContain('数据集管理')
    expect(aside![1]).not.toContain('表格内容')

    expect(markup.slice(aside!.index! + aside![0].length)).toContain('数据集管理')
  })

  it('keeps a page without a sidebar as the same single card root', () => {
    const markup = renderToStaticMarkup(
      createElement(
        ListPageCard,
        {
          title: '数据源管理',
          fullscreen
        },
        createElement('div', null, '表格内容')
      )
    )

    expect(markup.startsWith('<div data-slot="card"')).toBe(true)
    expect(markup).not.toContain('<aside')
    expect(markup.match(/data-slot="card"/g)).toHaveLength(1)
  })
})
