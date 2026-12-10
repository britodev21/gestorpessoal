import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import type { Category, Invoice } from '../../services/types'
import { moradia, salario } from '../categories/categoryFixtures'
import { februaryWithPurchases, nubankCard } from './cardFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const impostos: Category = { ...moradia, id: 'c9', name: 'Impostos e taxas' }
const march: Invoice = { ...februaryWithPurchases, month: '2027-03', closingDate: '2027-03-03', dueDate: '2027-03-10',
  status: 'OPEN', items: [] }

function handler(february: Invoice, onPost: (path: string, init?: RequestInit) => Response | undefined) {
  return (path: string, init?: RequestInit) => {
    if (init?.method === 'POST') return onPost(path, init)
    if (path === '/credit-cards/k1') return json(200, nubankCard)
    if (path === '/credit-cards/k1/invoices/2027-02') return json(200, { ...february, items: [] })
    if (path === '/credit-cards/k1/invoices/2027-03') return json(200, march)
    if (path === '/categories') return json(200, [moradia, salario, impostos])
    return undefined
  }
}

describe('ChargePage (/cartoes/:id/faturas/:mes/encargo)', () => {
  it('charges the chosen invoice, suggesting "Impostos e taxas"', async () => {
    const fetchMock = renderApp('/cartoes/k1/faturas/2027-02/encargo', handler(februaryWithPurchases, (path) =>
      path === '/credit-cards/k1/invoices/2027-02/charges' ? json(201, februaryWithPurchases) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Lançar encargo' })).toBeInTheDocument()
    expect(await screen.findByText(/Fatura de fevereiro\/2027 · Nubank/)).toBeInTheDocument()
    expect(screen.getByLabelText('Categoria')).toHaveValue('c9')
    await user.type(screen.getByLabelText('Descrição'), 'Anuidade')
    await user.type(screen.getByLabelText('Valor'), '40,00')
    await user.click(screen.getByRole('button', { name: 'Lançar' }))

    const post = fetchMock.mock.calls.find(([url, init]) => String(url).endsWith('/charges') && init?.method === 'POST')
    expect(bodyOf(post?.[1])).toEqual({ description: 'Anuidade', amount: '40.00', categoryId: 'c9',
      date: expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/) })
    expect(await screen.findByRole('heading', { name: 'Fatura de fevereiro/2027' })).toBeInTheDocument()
  })

  it('asks for the description and the amount', async () => {
    renderApp('/cartoes/k1/faturas/2027-02/encargo', handler(februaryWithPurchases, () => undefined))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Lançar' }))

    expect(screen.getByText('Informe a descrição.')).toBeInTheDocument()
    expect(screen.getByText('Informe o valor.')).toBeInTheDocument()
  })
})

describe('CarryOverPage (/cartoes/:id/faturas/:mes/levar-saldo)', () => {
  it('carries the remaining with interest to the next invoice', async () => {
    const fetchMock = renderApp('/cartoes/k1/faturas/2027-02/levar-saldo', handler(februaryWithPurchases, (path) =>
      path === '/credit-cards/k1/invoices/2027-02/carry-over' ? json(200, februaryWithPurchases) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Levar o saldo para a próxima fatura' })).toBeInTheDocument()
    expect(await screen.findByText(/Levar R\$\s1\.000,00 para a fatura de março\/2027/)).toBeInTheDocument()
    await user.type(screen.getByLabelText('Juros (opcional)'), '12,50')
    await user.click(screen.getByRole('button', { name: 'Levar o saldo' }))

    const post = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/carry-over'))
    expect(bodyOf(post?.[1])).toEqual({ interest: '12.50', iof: null })
    expect(await screen.findByRole('heading', { name: 'Fatura de março/2027' })).toBeInTheDocument()
  })

  it('carries a credit without interest fields', async () => {
    renderApp('/cartoes/k1/faturas/2027-02/levar-saldo', handler({ ...februaryWithPurchases, totalAmount: '-120.00',
      paidAmount: '0.00', remainingAmount: '0.00', credit: '120.00' }, () => undefined))

    expect(await screen.findByText(/Levar o crédito de R\$\s120,00 para a fatura de março\/2027/)).toBeInTheDocument()
    expect(screen.queryByLabelText('Juros (opcional)')).not.toBeInTheDocument()
  })
})
