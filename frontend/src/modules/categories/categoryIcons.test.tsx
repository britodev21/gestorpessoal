import { render } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { CategoryIcon } from './CategoryIcon'
import { CATEGORY_ICONS } from './categoryIcons'

describe('CategoryIcon', () => {
  it('renders a known Lucide icon', () => {
    const { container } = render(<CategoryIcon name="dog" />)

    const svg = container.querySelector('svg')
    expect(svg).not.toBeNull()
    expect(svg?.getAttribute('data-icon')).toBe('dog')
  })

  it('falls back to the generic icon for unknown names', () => {
    const { container } = render(<CategoryIcon name="nao-existe" />)

    expect(container.querySelector('svg')?.getAttribute('data-icon')).toBe('tag')
  })

  it('offers 24 icons, including every default category icon', () => {
    const names = CATEGORY_ICONS.map((icon) => icon.name)
    expect(names).toHaveLength(24)
    expect(names).toEqual(expect.arrayContaining([
      'home', 'utensils', 'car', 'heart-pulse', 'graduation-cap', 'party-popper', 'shopping-bag', 'receipt',
      'landmark', 'circle-ellipsis', 'briefcase', 'sparkles', 'trending-up', 'circle-plus',
    ]))
  })
})
