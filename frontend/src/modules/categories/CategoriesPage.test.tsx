import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Category } from '../../services/types'
import { callsTo, delayed, json } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import { antiga, misteriosa, moradia, salario } from './categoryFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('CategoriesPage', () => {
  it('shows expenses first and switches to incomes', async () => {
    renderApp('/categorias', (path) => (path === '/categories' ? json(200, [moradia, salario]) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('tab', { name: 'Despesas' })).toHaveAttribute('aria-selected', 'true')
    const panel = screen.getByRole('tabpanel')
    expect(await within(panel).findByRole('link', { name: 'Moradia' })).toHaveAttribute('href', '/categorias/c1')
    expect(within(panel).queryByText('Salário')).not.toBeInTheDocument()

    await user.click(screen.getByRole('tab', { name: 'Receitas' }))

    expect(screen.getByRole('tab', { name: 'Receitas' })).toHaveAttribute('aria-selected', 'true')
    expect(within(screen.getByRole('tabpanel')).getByRole('link', { name: 'Salário' })).toBeInTheDocument()
    expect(screen.queryByText('Moradia')).not.toBeInTheDocument()
  })

  it('new-category link follows the active tab', async () => {
    renderApp('/categorias', (path) => (path === '/categories' ? json(200, [moradia, salario]) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('link', { name: 'Nova categoria' })).toHaveAttribute('href', '/categorias/nova?tipo=EXPENSE')
    await user.click(screen.getByRole('tab', { name: 'Receitas' }))
    expect(screen.getByRole('link', { name: 'Nova categoria' })).toHaveAttribute('href', '/categorias/nova?tipo=INCOME')
  })

  it('reactivates an archived category', async () => {
    let categories: Category[] = [moradia, antiga]
    renderApp('/categorias', (path, init) => {
      if (path === '/categories') return json(200, categories)
      if (path === '/categories/c3/reactivate' && init?.method === 'POST') {
        categories = [moradia, { ...antiga, active: true }]
        return json(200, { ...antiga, active: true })
      }
      return undefined
    })
    const user = userEvent.setup()

    await user.click(await screen.findByText('Arquivadas (1)'))
    await user.click(screen.getByRole('button', { name: 'Reativar Antiga' }))

    expect(await within(screen.getByRole('tabpanel')).findByRole('link', { name: 'Antiga' })).toBeInTheDocument()
    expect(screen.queryByText(/Arquivadas/)).not.toBeInTheDocument()
  })

  it('renders unknown icons with the generic icon', async () => {
    renderApp('/categorias', (path) => (path === '/categories' ? json(200, [misteriosa]) : undefined))

    const link = await screen.findByRole('link', { name: 'Misteriosa' })
    expect(link.querySelector('svg')?.getAttribute('data-icon')).toBe('tag')
  })

  it('sends a single reactivation on double click', async () => {
    const fetchMock = renderApp('/categorias', (path, init) => {
      if (path === '/categories') return json(200, [moradia, antiga])
      if (path === '/categories/c3/reactivate' && init?.method === 'POST') return delayed(json(200, { ...antiga, active: true }))
      return undefined
    })
    const user = userEvent.setup()

    await user.click(await screen.findByText('Arquivadas (1)'))
    await user.dblClick(screen.getByRole('button', { name: 'Reativar Antiga' }))

    await waitFor(() => expect(callsTo(fetchMock, '/categories/c3/reactivate')).toHaveLength(1))
    await new Promise((resolve) => setTimeout(resolve, 50))
    expect(callsTo(fetchMock, '/categories/c3/reactivate')).toHaveLength(1)
  })
})
