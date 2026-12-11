import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { bancoAntigo, carteira, nubank } from '../modules/accounts/accountFixtures'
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

describe('HomePage (visão geral no formato do Wise)', () => {
  it('greets and offers one button to record a transaction', async () => {
    renderApp('/', api())

    expect(await screen.findByRole('heading', { name: 'Olá, Ana' })).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: 'Nova movimentação' })).toHaveAttribute('href', '/movimentacoes/nova?tipo=EXPENSE')
  })

  it('puts the balance alone first, then the four numbers in pairs, then the charts', async () => {
    renderApp('/', api())

    await screen.findByRole('region', { name: 'Saldo nas contas' })
    const names = screen.getAllByRole('region').map((region) => region.getAttribute('aria-labelledby'))
      .map((id) => document.getElementById(id ?? '')?.textContent)
    expect(names).toEqual(['Saldo nas contas', 'Receitas', 'Despesas', 'A pagar', 'Faturas', 'Onde foi o dinheiro',
      'Fluxo dos últimos 6 meses'])
  })

  it('opens the summary from the arrow of each chart card', async () => {
    renderApp('/', api())

    await screen.findByRole('region', { name: 'Despesas' })
    for (const name of ['Despesas', 'Receitas', 'Onde foi o dinheiro', 'Fluxo dos últimos 6 meses']) {
      expect(within(screen.getByRole('region', { name })).getByRole('link', { name: 'Ver resumo do mês' }))
        .toHaveAttribute('href', '/resumo')
    }
  })

  it('shows the month expenses by category with the change against the previous month', async () => {
    renderApp('/', api())

    const card = await screen.findByRole('region', { name: 'Despesas' })
    expect(card).toHaveTextContent(/R\$\s580,00/)
    expect(card).toHaveTextContent('↓ 86% vs dez')
    expect(within(screen.getByRole('region', { name: 'Onde foi o dinheiro' }))
      .getByRole('list', { name: 'Despesas por categoria' })).toHaveTextContent(/Moradia/)
  })

  it('shows the balance with the projection and a link to the accounts', async () => {
    renderApp('/', api())

    const card = await screen.findByRole('region', { name: 'Saldo nas contas' })
    expect(card).toHaveTextContent(/R\$\s5\.720,00/)
    expect(within(card).getByText(/Previsto em 31\/01/).parentElement).toHaveTextContent(/R\$\s5\.440,00/)
    expect(within(card).getByText(/^↓ R\$\s280,00 até 31\/01$/)).toBeInTheDocument()
    expect(within(card).getByRole('link', { name: /Ver contas/ })).toHaveAttribute('href', '/contas')
  })

  it('says the balance goes up when more comes in than goes out until the end of the month', async () => {
    renderApp('/', api(undefined, { ...dashboard, projectedBalance: '6000.00' }))

    const card = await screen.findByRole('region', { name: 'Saldo nas contas' })
    expect(within(card).getByText(/^↑ R\$\s280,00 até 31\/01$/)).toBeInTheDocument()
  })

  it('shows the share of the biggest category inside the donut', async () => {
    renderApp('/', api(undefined, { ...dashboard, expensesByCategory: [
      { categoryId: 'c1', amount: '300.00' }, { categoryId: 'c9', amount: '100.00' }] }))

    const card = await screen.findByRole('region', { name: 'Onde foi o dinheiro' })
    expect(within(card).getByText('maior gasto').parentElement).toHaveTextContent(/75%.*Moradia/)
  })

  it('switches the next days between 7 and 30 days and warns about overdue entries', async () => {
    renderApp('/', api())
    const user = userEvent.setup()

    const card = await screen.findByRole('region', { name: 'A pagar' })
    expect(within(card).getByText('a pagar').parentElement).toHaveTextContent(/R\$\s100,00/)
    await user.click(within(card).getByRole('radio', { name: '30 dias' }))
    expect(within(card).getByText('a pagar').parentElement).toHaveTextContent(/R\$\s400,00/)
    expect(within(card).getByText('a receber').parentElement).toHaveTextContent(/R\$\s500,00/)
    expect(within(card).getByRole('link', { name: /2 atrasados/ })).toHaveAttribute('href', '/previstos?situacao=atrasados')
    expect(within(card).getByRole('link', { name: /Agenda/ })).toHaveAttribute('href', '/previstos/agenda')
  })

  it('hides the overdue warning when nothing is late', async () => {
    renderApp('/', api(undefined, calmDashboard))

    const card = await screen.findByRole('region', { name: 'A pagar' })
    expect(within(card).queryByRole('link', { name: /atrasado/ })).not.toBeInTheDocument()
  })

  it('shows the month income with its change', async () => {
    renderApp('/', api())

    const card = await screen.findByRole('region', { name: 'Receitas' })
    expect(card).toHaveTextContent(/R\$\s5\.000,00/)
    expect(card).toHaveTextContent('↓ 19% vs dez')
  })

  it('shows the open invoices with the nearest one to pay', async () => {
    renderApp('/', api())

    const card = await screen.findByRole('region', { name: 'Faturas' })
    expect(card).toHaveTextContent(/R\$\s300,00/)
    expect(await within(card).findByText(/Fatura Nubank — fevereiro\/2027/)).toBeInTheDocument()
    expect(within(card).getByRole('link', { name: /Pagar/ })).toHaveAttribute('href', '/previstos/quitar?ids=e9')
  })

  it('shows the six-month flow', async () => {
    renderApp('/', api())

    expect(await screen.findByRole('region', { name: 'Fluxo dos últimos 6 meses' })).toBeInTheDocument()
    expect(screen.getByRole('table', { name: 'Fluxo dos últimos 6 meses' })).toBeInTheDocument()
  })

  it('shows the first-account call to action when there are none', async () => {
    renderApp('/', api([]))

    expect(await screen.findByRole('link', { name: 'Criar primeira conta' })).toHaveAttribute('href', '/contas/nova')
  })
})
