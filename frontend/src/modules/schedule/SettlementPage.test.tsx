import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, type Handler } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { bancoAntigo, carteira, nubank, todayInCampoGrande } from '../accounts/accountFixtures'
import { moradia, salario } from '../categories/categoryFixtures'
import { mercado } from '../transactions/transactionFixtures'
import { nubankCardAccount } from '../cards/cardFixtures'
import { aluguel, entryPageOf, faturaFevereiro, internet, luz, salarioPrevisto } from './scheduleFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const entries = { e1: aluguel, e2: luz, e3: internet, e4: salarioPrevisto, e9: faturaFevereiro }

/** API falsa com contas e os lançamentos de exemplo; {@code extra} responde o resto. */
function api(extra: Handler = () => undefined): Handler {
  return (path, init) => {
    const response = extra(path, init)
    if (response) return response
    if (path === '/accounts') return json(200, [nubank, carteira, bancoAntigo, nubankCardAccount])
    if (path === '/categories') return json(200, [moradia, salario])
    const match = /^\/scheduled-entries\/(e\d)$/.exec(path)
    if (match) return json(200, { ...entries[match[1] as keyof typeof entries], settlements: [] })
    if (path.startsWith('/scheduled-entries?')) return json(200, entryPageOf([]))
    return undefined
  }
}

const settled = (path: string, init?: RequestInit) =>
  path === '/settlements' && init?.method === 'POST' ? json(201, mercado) : undefined

function settleCalls(fetchMock: ReturnType<typeof renderApp>) {
  return fetchMock.mock.calls.filter(([input, init]) => String(input) === '/api/v1/settlements' && init?.method === 'POST')
}

describe('SettlementPage', () => {
  it('pays an invoice without interest, discount or card accounts (decisão 78)', async () => {
    renderApp('/previstos/quitar?ids=e9', api())

    const account = await screen.findByLabelText('Conta')
    expect(within(account).queryByRole('option', { name: /cartão/ })).not.toBeInTheDocument()
    expect(within(account).getByRole('option', { name: 'Nubank' })).toBeInTheDocument()
    expect(screen.getByLabelText('Valor a quitar')).toHaveValue('1.240,00')
    expect(screen.queryByRole('button', { name: 'Juros ou desconto' })).not.toBeInTheDocument()
  })

  it('refuses to mix the invoice with other entries', async () => {
    renderApp('/previstos/quitar?ids=e9,e1', api())

    expect(await screen.findByText('A fatura é paga sozinha. Volte e escolha só ela.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Salvar' })).not.toBeInTheDocument()
  })

  it('quita um lançamento com o valor que falta e volta para a lista', async () => {
    const fetchMock = renderApp('/previstos/quitar?ids=e1', api(settled))
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Registrar pagamento' })).toBeInTheDocument()
    expect(await screen.findByLabelText('Valor a quitar')).toHaveValue('1.500,00')
    expect(screen.getByLabelText('Conta')).toHaveValue('a1')
    expect(screen.getByLabelText('Descrição')).toHaveValue('Aluguel')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByRole('heading', { name: 'A pagar e receber' })).toBeInTheDocument()
    expect(bodyOf(settleCalls(fetchMock)[0][1])).toEqual({
      accountId: 'a1', date: todayInCampoGrande(), description: 'Aluguel', paymentMethod: null, notes: null,
      allocations: [{ scheduledEntryId: 'e1', amount: '1500.00', interestAmount: null, discountAmount: null }],
    })
  })

  it('com juros e desconto o total muda', async () => {
    const fetchMock = renderApp('/previstos/quitar?ids=e3', api(settled))
    const user = userEvent.setup()

    expect(await screen.findByLabelText('Valor a quitar')).toHaveValue('60,00')
    await user.selectOptions(screen.getByLabelText('Conta'), 'a1')
    await user.click(screen.getByRole('button', { name: 'Juros ou desconto' }))
    await user.type(screen.getByLabelText('Juros'), '5,00')
    await user.type(screen.getByLabelText('Desconto'), '2,00')

    expect(screen.getByText(/^Total:/)).toHaveTextContent(/R\$\s63,00/)
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    await screen.findByRole('heading', { name: 'A pagar e receber' })
    expect(bodyOf(settleCalls(fetchMock)[0][1])).toMatchObject({
      allocations: [{ scheduledEntryId: 'e3', amount: '60.00', interestAmount: '5.00', discountAmount: '2.00' }],
    })
  })

  it('quita dois de uma vez com a descrição "Pagamento de 2 lançamentos"', async () => {
    const fetchMock = renderApp('/previstos/quitar?ids=e2,e1', api(settled))
    const user = userEvent.setup()

    expect(await screen.findByLabelText('Descrição')).toHaveValue('Pagamento de 2 lançamentos')
    expect(screen.getAllByLabelText('Valor a quitar')).toHaveLength(2)
    expect(screen.getByText(/^Total:/)).toHaveTextContent(/R\$\s1\.700,00/)
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    await screen.findByRole('heading', { name: 'A pagar e receber' })
    const body = bodyOf(settleCalls(fetchMock)[0][1]) as { accountId: string; allocations: unknown[] }
    expect(body.accountId).toBe('a1')
    expect(body.allocations).toEqual([
      { scheduledEntryId: 'e2', amount: '200.00', interestAmount: null, discountAmount: null },
      { scheduledEntryId: 'e1', amount: '1500.00', interestAmount: null, discountAmount: null },
    ])
  })

  it('mostra o erro do servidor embaixo do valor do lançamento', async () => {
    renderApp('/previstos/quitar?ids=e1', api((path, init) => path === '/settlements' && init?.method === 'POST'
      ? json(400, {
        title: 'Dados inválidos', detail: 'Verifique os campos destacados.',
        errors: { 'allocations[0].amount': 'O valor passa do que falta quitar.' },
      })
      : undefined))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Salvar' }))

    const group = screen.getByRole('group', { name: /Aluguel/ })
    expect(await within(group).findByText('O valor passa do que falta quitar.')).toBeInTheDocument()
  })

  it('lançamento que não está em aberto não entra', async () => {
    renderApp('/previstos/quitar?ids=e4', api())

    expect(await screen.findByText('Escolha lançamentos em aberto da mesma aba.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Salvar' })).not.toBeInTheDocument()
  })
})
