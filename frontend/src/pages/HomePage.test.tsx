import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { bancoAntigo, carteira, nubank } from '../modules/accounts/accountFixtures'
import { nubankCardAccount } from '../modules/cards/cardFixtures'
import { moradia, salario } from '../modules/categories/categoryFixtures'
import { calmDashboard, dashboard } from '../modules/dashboard/dashboardFixtures'
import type { Account, Dashboard } from '../services/types'
import { json, type Handler } from '../test/fakeApi'
import { renderApp } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

function api(accounts: Account[] = [nubank, carteira, bancoAntigo], body: Dashboard = dashboard): Handler {
  return (path) => {
    if (path === '/accounts') return json(200, accounts)
    if (path === '/dashboard') return json(200, body)
    if (path === '/categories') return json(200, [moradia, salario])
    return undefined
  }
}

describe('HomePage (dashboard)', () => {
  it('shows the month numbers in four cards', async () => {
    renderApp('/', api())

    const summary = await screen.findByRole('region', { name: 'Resumo do mês' })
    expect(within(summary).getByText('Saldo nas contas').parentElement).toHaveTextContent(/R\$\s5\.720,00/)
    expect(within(summary).getByText('Faturas em aberto').parentElement).toHaveTextContent(/R\$\s300,00/)
    expect(within(summary).getByText('Receitas do mês').parentElement).toHaveTextContent(/R\$\s5\.000,00/)
    expect(within(summary).getByText('Despesas do mês').parentElement).toHaveTextContent(/R\$\s580,00/)
    expect(screen.getByRole('heading', { name: 'Olá, Ana' })).toBeInTheDocument()
    expect(screen.getByText('janeiro de 2027', { selector: 'header p' })).toBeInTheDocument()
  })

  it('warns about overdue entries with a link to them', async () => {
    renderApp('/', api())

    const alert = await screen.findByRole('link', { name: /2 atrasados/ })
    expect(alert).toHaveTextContent(/R\$\s180,00 a pagar/)
    expect(alert).not.toHaveTextContent('a receber')
    expect(alert).toHaveAttribute('href', '/previstos?situacao=atrasados')
  })

  it('has no overdue strip when nothing is late', async () => {
    renderApp('/', api(undefined, calmDashboard))

    expect(await screen.findByRole('region', { name: 'Resumo do mês' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /atrasado/ })).not.toBeInTheDocument()
    expect(screen.getByText('Nada em aberto.')).toBeInTheDocument()
  })

  it('shows the next days and the projected balance', async () => {
    renderApp('/', api())

    const next = await screen.findByRole('region', { name: 'Próximos dias' })
    const payable = within(next).getByRole('row', { name: /A pagar/ })
    expect(payable).toHaveTextContent(/R\$\s100,00.*R\$\s400,00/)
    expect(within(next).getByRole('row', { name: /A receber/ })).toHaveTextContent(/R\$\s500,00/)
    expect(within(next).getByText('Saldo previsto em 31/01').parentElement).toHaveTextContent(/R\$\s5\.440,00/)
  })

  it('lists the upcoming entries, overdue first, with a link to the agenda', async () => {
    renderApp('/', api())

    const upcoming = await screen.findByRole('region', { name: 'Próximos lançamentos' })
    const items = within(upcoming).getAllByRole('listitem')
    expect(items[0]).toHaveTextContent('Aluguel')
    expect(items[0]).toHaveTextContent('Atrasado')
    expect(within(items[2]).getByRole('link')).toHaveAttribute('href', '/cartoes/k1/faturas/2027-02')
    expect(within(upcoming).getByRole('link', { name: 'Ver agenda' })).toHaveAttribute('href', '/previstos/agenda')
  })

  it('keeps the shortcuts and the account list without cards', async () => {
    const card = { ...nubankCardAccount, name: 'Roxinho', balance: '-500.00' }
    renderApp('/', api([nubank, card]))

    expect(await screen.findByRole('link', { name: 'Nova despesa' })).toHaveAttribute('href', '/movimentacoes/nova?tipo=EXPENSE')
    expect(screen.getByRole('link', { name: 'Nova receita' })).toHaveAttribute('href', '/movimentacoes/nova?tipo=INCOME')
    expect(screen.getByRole('link', { name: 'Transferir' })).toHaveAttribute('href', '/movimentacoes/nova?tipo=TRANSFER')
    const list = screen.getByRole('list', { name: 'Contas ativas' })
    expect(within(list).getByRole('link', { name: /Nubank/ })).toBeInTheDocument()
    expect(within(list).queryByText('Roxinho')).not.toBeInTheDocument()
  })

  it('shows the first-account call to action when there are none', async () => {
    renderApp('/', api([]))

    expect(await screen.findByRole('link', { name: 'Criar primeira conta' })).toHaveAttribute('href', '/contas/nova')
  })
})
