import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import type { Category, EntryStatus, Loan, LoanPreview } from '../../services/types'
import { carteira, nubank } from '../accounts/accountFixtures'
import { moradia, salario } from '../categories/categoryFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const contas: Category = { ...moradia, id: 'c7', name: 'Contas e serviços' }

const installment = (number: number, dueDate: string, status: EntryStatus) => ({
  number, dueDate, amount: '916.23', principal: '767.23', interest: '149.00', entryId: `e${number}`, status,
})

const carro: Loan = {
  id: 'l1', name: 'Financiamento do carro', lender: 'Banco X', principal: '10000.00', system: 'PRICE',
  interestRate: '0.014900', installmentAmount: null, installmentCount: 12, startDate: '2027-01-15',
  firstDueDate: '2027-02-10', categoryId: 'c7', accountId: 'a1', notes: null, status: 'ACTIVE', balance: '9232.77',
  totalAmount: '10994.73', totalInterest: '994.73', paidAmount: '916.23', paidCount: 1, nextDueDate: '2027-03-10',
  nextAmount: '916.23', cancelReason: null,
  installments: [installment(1, '2027-02-10', 'PAID'), installment(2, '2027-03-10', 'PENDING')],
}

const preview: LoanPreview = {
  totalAmount: '10994.73', totalInterest: '994.73',
  installments: [installment(1, '2027-02-10', 'PENDING'), { ...installment(12, '2028-01-10', 'PENDING'), amount: '916.20' }],
}

function handler(onPost: (path: string, init?: RequestInit) => Response | undefined = () => undefined) {
  return (path: string, init?: RequestInit) => {
    if (init?.method === 'POST') return onPost(path, init)
    if (path === '/loans') return json(200, [{ ...carro, installments: null }])
    if (path === '/loans/l1') return json(200, carro)
    if (path === '/categories') return json(200, [moradia, salario, contas])
    if (path === '/accounts') return json(200, [nubank, carteira])
    return undefined
  }
}

describe('LoansPage (/previstos/emprestimos)', () => {
  it('lists the contracts with what is owed and the next installment', async () => {
    renderApp('/previstos/emprestimos', handler())

    const row = await screen.findByRole('link', { name: /Financiamento do carro/ })
    expect(row).toHaveAttribute('href', '/previstos/emprestimos/l1')
    expect(row).toHaveTextContent('Banco X')
    expect(row).toHaveTextContent(/Saldo devedor\s*R\$\s9\.232,77/)
    expect(row).toHaveTextContent('1 de 12 pagas')
    expect(row).toHaveTextContent(/Próxima 10\/03\/2027 · R\$\s916,23/)
    expect(row).toHaveTextContent('Ativo')
    const nav = screen.getByRole('navigation', { name: 'Seções de A pagar e receber' })
    expect(within(nav).getByRole('link', { name: 'Empréstimos' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('link', { name: 'Novo empréstimo' })).toHaveAttribute('href', '/previstos/emprestimos/novo')
  })
})

describe('LoanFormPage (/previstos/emprestimos/novo)', () => {
  it('previews the schedule and saves the contract', async () => {
    const fetchMock = renderApp('/previstos/emprestimos/novo', handler((path) => {
      if (path === '/loans/preview') return json(200, preview)
      if (path === '/loans') return json(201, carro)
      return undefined
    }))
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Nome'), 'Financiamento do carro')
    await user.type(screen.getByLabelText('Credor (opcional)'), 'Banco X')
    await user.type(screen.getByLabelText('Valor recebido'), '10.000,00')
    await user.type(screen.getByLabelText('Taxa ao mês (%)'), '1,49')
    await user.clear(screen.getByLabelText('Parcelas'))
    await user.type(screen.getByLabelText('Parcelas'), '12')
    await user.type(screen.getByLabelText('Primeiro vencimento'), '2027-02-10')
    await user.selectOptions(screen.getByLabelText('Conta que recebeu (opcional)'), 'a1')
    expect(screen.getByLabelText('Categoria')).toHaveValue('c7')
    await user.click(screen.getByRole('button', { name: 'Calcular parcelas' }))

    const summary = await screen.findByRole('group', { name: 'Prévia do cronograma' })
    expect(summary).toHaveTextContent(/1ª parcela R\$\s916,23/)
    expect(summary).toHaveTextContent(/última R\$\s916,20/)
    expect(summary).toHaveTextContent(/Total a pagar R\$\s10\.994,73/)
    expect(summary).toHaveTextContent(/juros R\$\s994,73/)

    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    const post = fetchMock.mock.calls.find(([url, init]) => String(url).endsWith('/api/v1/loans') && init?.method === 'POST')
    expect(bodyOf(post?.[1])).toEqual({
      name: 'Financiamento do carro', lender: 'Banco X', principal: '10000.00', system: 'PRICE',
      interestRate: '0.014900', installmentAmount: null, installmentCount: 12,
      startDate: expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/), firstDueDate: '2027-02-10', categoryId: 'c7',
      accountId: 'a1', notes: null,
    })
    expect(await screen.findByRole('heading', { name: 'Financiamento do carro' })).toBeInTheDocument()
  })

  it('asks for the installment amount when it is given', async () => {
    renderApp('/previstos/emprestimos/novo', handler())
    const user = userEvent.setup()

    await user.selectOptions(await screen.findByLabelText('Sistema de amortização'), 'FIXED')
    expect(screen.queryByLabelText('Taxa ao mês (%)')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(screen.getByText('Informe o valor da parcela.')).toBeInTheDocument()
    expect(screen.getByText('Informe o nome.')).toBeInTheDocument()
  })
})

describe('LoanPage (/previstos/emprestimos/:id)', () => {
  it('shows what is owed, the schedule and cancels with a reason', async () => {
    const fetchMock = renderApp('/previstos/emprestimos/l1', handler((path) =>
      path === '/loans/l1/cancel' ? json(200, { ...carro, status: 'CANCELED' }) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Financiamento do carro' })).toBeInTheDocument()
    expect(screen.getByText('Saldo devedor').parentElement).toHaveTextContent(/R\$\s9\.232,77/)
    expect(screen.getByText(/Pago 1 de 12/)).toHaveTextContent(/R\$\s916,23 de R\$\s10\.994,73/)
    expect(screen.getByText(/Price 1,49% a\.m\./)).toBeInTheDocument()
    const rows = within(screen.getByRole('list', { name: 'Cronograma' })).getAllByRole('listitem')
    expect(rows).toHaveLength(2)
    expect(rows[0]).toHaveTextContent('Pago')
    expect(within(rows[1]).getByRole('link', { name: /Parcela 2/ })).toHaveAttribute('href', '/previstos/e2')
    expect(rows[1]).toHaveTextContent(/juros R\$\s149,00/)

    await user.click(screen.getByRole('button', { name: 'Cancelar contrato' }))
    await user.type(screen.getByLabelText('Motivo do cancelamento'), 'Quitei no banco')
    await user.click(screen.getByRole('button', { name: 'Confirmar cancelamento' }))

    const post = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/loans/l1/cancel'))
    expect(bodyOf(post?.[1])).toEqual({ reason: 'Quitei no banco' })
  })
})
