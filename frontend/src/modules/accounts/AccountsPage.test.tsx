import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { callsTo, delayed, json } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import type { Account } from '../../services/types'
import type { Handler } from '../../test/fakeApi'
import {
  februaryWithPurchases, interCard, interCardAccount, nubankCard, nubankCardAccount,
} from '../cards/cardFixtures'
import { bancoAntigo, carteira, nubank } from './accountFixtures'

/** Sem cartões, além das rotas do teste. */
function withCards(handler: Handler, cards: unknown[] = []): Handler {
  return (path, init) => (path === '/credit-cards' ? json(200, cards) : handler(path, init))
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('AccountsPage', () => {
  it('shows active accounts, total and archived section', async () => {
    renderApp('/contas', withCards((path) => (path === '/accounts' ? json(200, [nubank, carteira, bancoAntigo]) : undefined)))

    const active = await screen.findByRole('list', { name: 'Contas ativas' })
    expect(within(active).getByRole('link', { name: /Nubank/ })).toHaveAttribute('href', '/contas/a1')
    expect(within(active).getByText(/R\$\s2\.000,00/)).toBeInTheDocument()
    expect(within(active).getByText(/-R\$\s150,50/)).toBeInTheDocument()
    expect(within(active).queryByText('Banco antigo')).not.toBeInTheDocument()
    expect(screen.getByText('Saldo total').parentElement).toHaveTextContent(/R\$\s1\.849,50/)
    expect(screen.getByText('Arquivadas (1)')).toBeInTheDocument()
  })

  it('reactivates an archived account', async () => {
    let accounts: Account[] = [nubank, bancoAntigo]
    const fetchMock = renderApp('/contas', (path, init) => {
      if (path === '/credit-cards') return json(200, [])
      if (path === '/accounts') return json(200, accounts)
      if (path === '/accounts/a3/reactivate' && init?.method === 'POST') {
        accounts = [nubank, { ...bancoAntigo, active: true }]
        return json(200, { ...bancoAntigo, active: true })
      }
      return undefined
    })
    const user = userEvent.setup()

    await user.click(await screen.findByText('Arquivadas (1)'))
    await user.click(screen.getByRole('button', { name: 'Reativar Banco antigo' }))

    const active = await screen.findByRole('list', { name: 'Contas ativas' })
    expect(await within(active).findByRole('link', { name: /Banco antigo/ })).toBeInTheDocument()
    expect(screen.queryByText(/Arquivadas/)).not.toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([input, init]) =>
      String(input) === '/api/v1/accounts/a3/reactivate' && init?.method === 'POST')).toBe(true)
  })

  it('shows empty state', async () => {
    renderApp('/contas', withCards((path) => (path === '/accounts' ? json(200, []) : undefined)))

    expect(await screen.findByText('Você ainda não tem contas.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Criar primeira conta' })).toHaveAttribute('href', '/contas/nova')
  })

  it('sends a single reactivation on double click', async () => {
    const fetchMock = renderApp('/contas', (path, init) => {
      if (path === '/credit-cards') return json(200, [])
      if (path === '/accounts') return json(200, [nubank, bancoAntigo])
      if (path === '/accounts/a3/reactivate' && init?.method === 'POST') return delayed(json(200, { ...bancoAntigo, active: true }))
      return undefined
    })
    const user = userEvent.setup()

    await user.click(await screen.findByText('Arquivadas (1)'))
    await user.dblClick(screen.getByRole('button', { name: 'Reativar Banco antigo' }))

    await waitFor(() => expect(callsTo(fetchMock, '/accounts/a3/reactivate')).toHaveLength(1))
    await new Promise((resolve) => setTimeout(resolve, 50))
    expect(callsTo(fetchMock, '/accounts/a3/reactivate')).toHaveLength(1)
  })

  it('keeps cards out of the account list and the total, in a section of their own', async () => {
    const card = { ...nubankCard, available: '3760.00', currentInvoice: februaryWithPurchases }
    renderApp('/contas', withCards((path) => (path === '/accounts'
      ? json(200, [nubank, { ...nubankCardAccount, name: 'Roxinho', balance: '-1240.00' }])
      : undefined), [{ ...card, name: 'Roxinho' }]))

    const active = await screen.findByRole('list', { name: 'Contas ativas' })
    expect(within(active).queryByText('Roxinho')).not.toBeInTheDocument()
    expect(screen.getByText('Saldo total').parentElement).toHaveTextContent(/R\$\s2\.000,00/)
    const cards = screen.getByRole('list', { name: 'Cartões ativos' })
    expect(within(cards).getByRole('link', { name: /Roxinho/ })).toHaveAttribute('href', '/cartoes/k1')
    expect(within(cards).getByText(/Fatura atual/)).toHaveTextContent(/R\$\s1\.240,00 · fecha 03\/02/)
    expect(within(cards).getByText(/Disponível/)).toHaveTextContent(/R\$\s3\.760,00 de R\$\s5\.000,00/)
    expect(within(cards).getByRole('meter', { name: 'Limite usado' })).toHaveAttribute('aria-valuenow', '1240')
    expect(screen.getByRole('link', { name: 'Novo cartão' })).toHaveAttribute('href', '/cartoes/novo')
  })

  it('shows the empty card state', async () => {
    renderApp('/contas', withCards((path) => (path === '/accounts' ? json(200, [nubank]) : undefined)))
    expect(await screen.findByText('Nenhum cartão ainda.')).toBeInTheDocument()
  })

  it('reactivates an archived card through its account', async () => {
    let inter = interCard
    const fetchMock = renderApp('/contas', (path, init) => {
      if (path === '/credit-cards') return json(200, [nubankCard, inter])
      if (path === '/accounts') return json(200, [nubank, { ...interCardAccount, active: inter.active }])
      if (path === '/accounts/c2/reactivate' && init?.method === 'POST') {
        inter = { ...interCard, active: true }
        return json(200, { ...interCardAccount, active: true })
      }
      return undefined
    })
    const user = userEvent.setup()

    await user.click(await screen.findByText('Arquivados (1)'))
    await user.click(screen.getByRole('button', { name: 'Reativar Inter' }))

    const cards = await screen.findByRole('list', { name: 'Cartões ativos' })
    expect(await within(cards).findByRole('link', { name: /Inter/ })).toBeInTheDocument()
    expect(screen.queryByText(/Arquivados/)).not.toBeInTheDocument()
    expect(callsTo(fetchMock, '/accounts/c2/reactivate')).toHaveLength(1)
  })
})
