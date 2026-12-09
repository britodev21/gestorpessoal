import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { Category } from '../../services/types'
import { CategoryBars } from './CategoryBars'

const names = ['Moradia', 'Alimentação', 'Transporte', 'Saúde', 'Lazer', 'Educação', 'Compras', 'Impostos']
const categories: Category[] = names.map((name, index) => ({
  id: `c${index + 1}`, name, type: 'EXPENSE', color: '#1F5F4A', icon: 'tag', active: true,
}))

describe('CategoryBars', () => {
  it('shows the six largest and folds the rest into "Outras"', () => {
    const items = names.map((_, index) => ({ categoryId: `c${index + 1}`, amount: `${(8 - index) * 100}.00` }))

    render(<CategoryBars items={items} categories={categories} />)

    const rows = within(screen.getByRole('list', { name: 'Despesas do mês por categoria' })).getAllByRole('listitem')
    expect(rows).toHaveLength(7)
    expect(rows[0]).toHaveTextContent(/Moradia.*R\$\s800,00/)
    expect(rows[5]).toHaveTextContent(/Educação.*R\$\s300,00/)
    // Compras (200) + Impostos (100)
    expect(rows[6]).toHaveTextContent(/Outras.*R\$\s300,00/)
  })

  it('shows every category when there are six or fewer', () => {
    render(<CategoryBars items={[{ categoryId: 'c1', amount: '200.00' }]} categories={categories} />)

    const rows = within(screen.getByRole('list', { name: 'Despesas do mês por categoria' })).getAllByRole('listitem')
    expect(rows).toHaveLength(1)
    expect(screen.queryByText('Outras')).not.toBeInTheDocument()
  })

  it('says when the month has no expenses', () => {
    render(<CategoryBars items={[]} categories={categories} />)

    expect(screen.getByText('Nenhuma despesa neste mês.')).toBeInTheDocument()
  })
})
