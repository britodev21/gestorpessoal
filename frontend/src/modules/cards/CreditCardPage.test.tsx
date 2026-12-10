import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { callsTo, json } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import type { CreditCard, Invoice } from '../../services/types'
import { emptyFebruary, februaryWithPurchases, nubankCard } from './cardFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const march: Invoice = { ...emptyFebruary, month: '2027-03', closingDate: '2027-03-03', dueDate: '2027-03-10',
  totalAmount: '410.00', remainingAmount: '410.00', entryId: 'e10' }
const january: Invoice = { ...emptyFebruary, month: '2027-01', closingDate: '2027-01-03', dueDate: '2027-01-10',
  totalAmount: '980.00', paidAmount: '980.00', status: 'PAID', entryId: 'e8' }

/** Nubank com R$ 1.240,00 usados e três faturas. */
const card: CreditCard = {
  ...nubankCard, available: '3760.00', currentInvoice: { ...februaryWithPurchases, status: 'OPEN' },
  invoices: [march, februaryWithPurchases, january],
}

describe('CreditCardPage', () => {
  it('highlights the current invoice and lists the others with their status', async () => {
    renderApp('/cartoes/k1', (path) => (path === '/credit-cards/k1' ? json(200, card) : undefined))

    expect(await screen.findByRole('heading', { name: 'Nubank' })).toBeInTheDocument()
    expect(screen.getByText(/Limite usado/)).toHaveTextContent(/R\$\s1\.240,00/)
    expect(screen.getByText(/Disponível/)).toHaveTextContent(/R\$\s3\.760,00 de R\$\s5\.000,00/)
    const current = screen.getByRole('region', { name: 'Fatura de fevereiro · Aberta' })
    expect(within(current).getByText(/Fecha 03\/02 · vence 10\/02/)).toBeInTheDocument()
    expect(within(current).getByRole('link', { name: 'Nova compra' }))
      .toHaveAttribute('href', '/movimentacoes/nova?tipo=EXPENSE&conta=c1')
    expect(within(current).getByRole('link', { name: 'Ver fatura' })).toHaveAttribute('href', '/cartoes/k1/faturas/2027-02')

    const list = screen.getByRole('list', { name: 'Faturas' })
    const rows = within(list).getAllByRole('listitem')
    expect(rows).toHaveLength(3)
    expect(rows[0]).toHaveTextContent(/março\/2027.*R\$\s410,00.*Aberta/)
    // a fatura ainda aberta se paga pela página dela; na lista, "Pagar" só depois do fechamento
    expect(within(rows[0]).queryByRole('link', { name: /Pagar/ })).not.toBeInTheDocument()
    expect(within(rows[1]).getByRole('link', { name: 'Pagar fevereiro/2027' }))
      .toHaveAttribute('href', '/previstos/quitar?ids=e9')
    expect(within(rows[2]).queryByRole('link', { name: /Pagar/ })).not.toBeInTheDocument()
    expect(rows[2]).toHaveTextContent('Paga')
  })

  it('hides "Ver fatura" while the current invoice does not exist', async () => {
    renderApp('/cartoes/k1', (path) => (path === '/credit-cards/k1' ? json(200, { ...nubankCard, invoices: [] }) : undefined))

    expect(await screen.findByText('Nenhuma fatura ainda.')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Ver fatura' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Editar cartão' })).toHaveAttribute('href', '/cartoes/k1/editar')
  })

  it('shows why a card with debt cannot be archived', async () => {
    renderApp('/cartoes/k1', (path, init) => {
      if (path === '/accounts/c1/archive' && init?.method === 'POST') {
        return json(409, { title: 'Saldo diferente de zero', detail: 'Só é possível arquivar uma conta com saldo zero.' })
      }
      return path === '/credit-cards/k1' ? json(200, card) : undefined
    })
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Arquivar' }))
    await user.click(screen.getByRole('button', { name: 'Confirmar arquivamento' }))

    expect(await screen.findByText('Só é possível arquivar uma conta com saldo zero.')).toBeInTheDocument()
  })

  it('reactivates an archived card', async () => {
    let active = false
    const fetchMock = renderApp('/cartoes/k1', (path, init) => {
      if (path === '/accounts/c1/reactivate' && init?.method === 'POST') {
        active = true
        return json(200, {})
      }
      return path === '/credit-cards/k1' ? json(200, { ...card, active }) : undefined
    })
    const user = userEvent.setup()

    expect(await screen.findByText('Cartão arquivado.')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Nova compra' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Reativar' }))

    expect(await screen.findByRole('link', { name: 'Nova compra' })).toBeInTheDocument()
    expect(callsTo(fetchMock, '/accounts/c1/reactivate')).toHaveLength(1)
  })
})
