import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { bancoAntigo, carteira, nubank } from '../modules/accounts/accountFixtures'
import { nubankCardAccount } from '../modules/cards/cardFixtures'
import { json } from '../test/fakeApi'
import { renderApp } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('HomePage', () => {
  it('shows total and active accounts', async () => {
    renderApp('/', (path) => (path === '/accounts' ? json(200, [nubank, carteira, bancoAntigo]) : undefined))

    const list = await screen.findByRole('list', { name: 'Contas ativas' })
    expect(within(list).getByRole('link', { name: /Nubank/ })).toHaveAttribute('href', '/contas/a1')
    expect(within(list).getByRole('link', { name: /Carteira/ })).toHaveAttribute('href', '/contas/a2')
    expect(within(list).queryByText('Banco antigo')).not.toBeInTheDocument()
    expect(screen.getByText('Saldo total').parentElement).toHaveTextContent(/R\$\s1\.849,50/)
    expect(screen.getByRole('heading', { name: 'Olá, Ana' })).toBeInTheDocument()
  })

  it('leaves credit cards out of the total and the list (§12 item 26)', async () => {
    const card = { ...nubankCardAccount, name: 'Roxinho', balance: '-500.00' }
    renderApp('/', (path) => (path === '/accounts' ? json(200, [nubank, card]) : undefined))

    const list = await screen.findByRole('list', { name: 'Contas ativas' })
    expect(within(list).queryByText('Roxinho')).not.toBeInTheDocument()
    expect(screen.getByText('Saldo total').parentElement).toHaveTextContent(/R\$\s2\.000,00/)
  })

  it('offers shortcuts to record transactions', async () => {
    renderApp('/', (path) => (path === '/accounts' ? json(200, [nubank]) : undefined))

    expect(await screen.findByRole('link', { name: 'Nova despesa' })).toHaveAttribute('href', '/movimentacoes/nova?tipo=EXPENSE')
    expect(screen.getByRole('link', { name: 'Nova receita' })).toHaveAttribute('href', '/movimentacoes/nova?tipo=INCOME')
    expect(screen.getByRole('link', { name: 'Transferir' })).toHaveAttribute('href', '/movimentacoes/nova?tipo=TRANSFER')
  })

  it('shows the first-account call to action when there are none', async () => {
    renderApp('/', (path) => (path === '/accounts' ? json(200, []) : undefined))

    expect(await screen.findByRole('link', { name: 'Criar primeira conta' })).toHaveAttribute('href', '/contas/nova')
  })
})
