import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import type { Invoice } from '../../services/types'
import { moradia } from '../categories/categoryFixtures'
import { februaryWithPurchases, nubankCard } from './cardFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const invoice: Invoice = {
  ...februaryWithPurchases,
  items: [
    { transactionId: 't1', kind: 'PURCHASE', date: '2027-01-10', description: 'Mercado', categoryId: 'c1', installmentNumber: 1,
      installmentCount: 1, amount: '240.00', canceled: false },
    { transactionId: 't2', kind: 'PURCHASE', date: '2027-01-12', description: 'Geladeira', categoryId: 'c1', installmentNumber: 2,
      installmentCount: 3, amount: '1000.00', canceled: false },
    { transactionId: 't3', kind: 'PURCHASE', date: '2027-01-14', description: 'Tênis', categoryId: 'c1', installmentNumber: 1,
      installmentCount: 1, amount: '300.00', canceled: true },
  ],
}

function handler(body: Invoice) {
  return (path: string) => {
    if (path === '/credit-cards/k1') return json(200, nubankCard)
    if (path === '/credit-cards/k1/invoices/2027-02') return json(200, body)
    if (path === '/categories') return json(200, [moradia])
    return undefined
  }
}

describe('InvoicePage', () => {
  it('shows totals and items with installments and the canceled ones', async () => {
    renderApp('/cartoes/k1/faturas/2027-02', handler(invoice))

    expect(await screen.findByRole('heading', { name: 'Fatura de fevereiro/2027' })).toBeInTheDocument()
    expect(await screen.findByText('Fechada')).toBeInTheDocument()
    expect(screen.getByText(/Fecha 03\/02 · vence 10\/02/)).toBeInTheDocument()
    expect(screen.getByText('Total').parentElement).toHaveTextContent(/R\$\s1\.240,00/)
    expect(screen.getByText('Pago').parentElement).toHaveTextContent(/R\$\s240,00/)
    expect(screen.getByText('Restante').parentElement).toHaveTextContent(/R\$\s1\.000,00/)
    expect(screen.getByRole('link', { name: 'Pagar fatura' })).toHaveAttribute('href', '/previstos/quitar?ids=e9')

    const items = within(screen.getByRole('list', { name: 'Compras da fatura' })).getAllByRole('listitem')
    expect(items).toHaveLength(3)
    expect(within(items[0]).getByRole('link', { name: 'Mercado' })).toHaveAttribute('href', '/movimentacoes/t1')
    expect(items[0]).toHaveTextContent('Moradia')
    expect(items[0]).not.toHaveTextContent('parcela')
    expect(items[1]).toHaveTextContent('parcela 2 de 3')
    expect(items[2]).toHaveTextContent('Cancelada')
  })

  it('shows refunds, charges and carried balances with their kind', async () => {
    renderApp('/cartoes/k1/faturas/2027-02', handler({ ...invoice, items: [
      { transactionId: null, kind: 'CARRYOVER', date: '2027-01-03', description: 'Saldo da fatura de janeiro/2027',
        categoryId: null, installmentNumber: null, installmentCount: null, amount: '200.00', canceled: false },
      { transactionId: 't4', kind: 'REFUND', date: '2027-01-15', description: 'Estorno: Mercado', categoryId: 'c1',
        installmentNumber: 1, installmentCount: 1, amount: '-20.00', canceled: false },
      { transactionId: 't5', kind: 'CHARGE', date: '2027-01-20', description: 'Anuidade', categoryId: 'c1',
        installmentNumber: 1, installmentCount: 1, amount: '40.00', canceled: false },
    ] }))

    const items = within(await screen.findByRole('list', { name: 'Compras da fatura' })).getAllByRole('listitem')
    expect(items[0]).toHaveTextContent('Saldo levado')
    expect(within(items[0]).queryByRole('link')).not.toBeInTheDocument()
    expect(within(items[1]).getByRole('link', { name: 'Estorno: Mercado' })).toHaveAttribute('href', '/movimentacoes/t4')
    expect(items[1]).toHaveTextContent('Estorno')
    expect(items[1]).toHaveTextContent(/−R\$\s20,00/)
    expect(items[2]).toHaveTextContent('Encargo')
  })

  it('shows the credit when refunds pass the purchases', async () => {
    renderApp('/cartoes/k1/faturas/2027-02', handler({ ...invoice, totalAmount: '-120.00', paidAmount: '0.00',
      remainingAmount: '0.00', credit: '120.00', status: 'PAID', entryId: null }))

    expect(await screen.findByText('Crédito')).toBeInTheDocument()
    expect(screen.getByText('Crédito').parentElement).toHaveTextContent(/R\$\s120,00/)
    expect(screen.queryByText('Restante')).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Levar o saldo para a próxima fatura' }))
      .toHaveAttribute('href', '/cartoes/k1/faturas/2027-02/levar-saldo')
  })

  it('sums the invoice by category', async () => {
    renderApp('/cartoes/k1/faturas/2027-02', handler({ ...invoice,
      byCategory: [{ categoryId: 'c1', amount: '1240.00' }] }))

    const summary = await screen.findByRole('list', { name: 'Total por categoria' })
    expect(within(summary).getByRole('listitem')).toHaveTextContent(/Moradia.*R\$\s1\.240,00/)
  })

  it('offers to charge and to carry the balance of a closed invoice', async () => {
    renderApp('/cartoes/k1/faturas/2027-02', handler(invoice))

    expect(await screen.findByRole('link', { name: 'Lançar encargo' }))
      .toHaveAttribute('href', '/cartoes/k1/faturas/2027-02/encargo')
    expect(screen.getByRole('link', { name: 'Levar o saldo para a próxima fatura' }))
      .toHaveAttribute('href', '/cartoes/k1/faturas/2027-02/levar-saldo')
  })

  it('does not carry the balance of an open invoice nor charge a paid one', async () => {
    renderApp('/cartoes/k1/faturas/2027-02', handler({ ...invoice, status: 'OPEN' }))
    expect(await screen.findByRole('link', { name: 'Lançar encargo' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Levar o saldo para a próxima fatura' })).not.toBeInTheDocument()
  })

  it('has no pay button once nothing remains', async () => {
    renderApp('/cartoes/k1/faturas/2027-02', handler({ ...invoice, paidAmount: '1240.00', remainingAmount: '0.00',
      status: 'PAID' }))

    expect(await screen.findByText('Paga')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Pagar fatura' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Lançar encargo' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Levar o saldo para a próxima fatura' })).not.toBeInTheDocument()
  })

  it('shows the empty state', async () => {
    renderApp('/cartoes/k1/faturas/2027-02', handler({ ...invoice, items: [] }))

    expect(await screen.findByText('Nenhuma compra nesta fatura.')).toBeInTheDocument()
  })

  it('shows when the invoice does not exist', async () => {
    renderApp('/cartoes/k1/faturas/2027-05', (path) => {
      if (path === '/credit-cards/k1/invoices/2027-05') {
        return json(404, { title: 'Fatura não encontrada', detail: 'Este cartão não tem fatura nesse mês.' })
      }
      return handler(invoice)(path)
    })

    expect(await screen.findByText('Fatura não encontrada')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Voltar para o cartão' })).toHaveAttribute('href', '/cartoes/k1')
  })
})
