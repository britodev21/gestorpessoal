import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { callsTo, json } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { nubankCard } from './cardFixtures'

beforeEach(() => {
  // 15/01/2027, 11:00 em Campo Grande: a próxima fatura de um cartão que fecha dia 3 é a de fevereiro
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date('2027-01-15T15:00:00Z'))
})

afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('CreditCardFormPage', () => {
  it('creates a card with the next invoice hint', async () => {
    const fetchMock = renderApp('/cartoes/novo', (path, init) => {
      if (path === '/credit-cards' && init?.method === 'POST') return json(201, nubankCard)
      return undefined
    })
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Nome'), 'Nubank')
    await user.selectOptions(screen.getByLabelText('Bandeira'), 'Mastercard')
    await user.type(screen.getByLabelText('Limite'), '5.000,00')
    await user.type(screen.getByLabelText('Dia de fechamento'), '3')
    await user.type(screen.getByLabelText('Dia de vencimento'), '10')
    expect(screen.getByText('Fatura de fevereiro: fecha 03/02, vence 10/02')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    await vi.waitFor(() => expect(callsTo(fetchMock, '/credit-cards')).toHaveLength(1))
    const post = callsTo(fetchMock, '/credit-cards')[0]
    expect(bodyOf(post[1])).toEqual({ name: 'Nubank', brand: 'MASTERCARD', creditLimit: '5000.00', closingDay: 3,
      dueDay: 10 })
  })

  it('moves the hint when closing comes after due', async () => {
    renderApp('/cartoes/novo')
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Dia de fechamento'), '28')
    await user.type(screen.getByLabelText('Dia de vencimento'), '5')

    expect(screen.getByText('Fatura de fevereiro: fecha 28/01, vence 05/02')).toBeInTheDocument()
  })

  it('checks the fields before calling the API', async () => {
    const fetchMock = renderApp('/cartoes/novo')
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Dia de fechamento'), '32')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByText('Informe o nome.')).toBeInTheDocument()
    expect(screen.getByText('Escolha a bandeira.')).toBeInTheDocument()
    expect(screen.getByText('Informe o limite.')).toBeInTheDocument()
    expect(screen.getByText('Use um dia de 1 a 31.')).toBeInTheDocument()
    expect(screen.getByText('Informe o dia de vencimento.')).toBeInTheDocument()
    expect(callsTo(fetchMock, '/credit-cards')).toHaveLength(0)
  })

  it('shows field errors from the server', async () => {
    renderApp('/cartoes/novo', (path, init) => (path === '/credit-cards' && init?.method === 'POST'
      ? json(409, { title: 'Nome já usado', detail: 'Já existe uma conta com esse nome.',
        errors: { name: 'Já existe uma conta com esse nome.' } })
      : undefined))
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Nome'), 'Nubank')
    await user.selectOptions(screen.getByLabelText('Bandeira'), 'Visa')
    await user.type(screen.getByLabelText('Limite'), '100')
    await user.type(screen.getByLabelText('Dia de fechamento'), '3')
    await user.type(screen.getByLabelText('Dia de vencimento'), '10')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByText('Já existe uma conta com esse nome.')).toBeInTheDocument()
  })

  it('edits a card and warns that new days only apply to new invoices', async () => {
    const fetchMock = renderApp('/cartoes/k1/editar', (path, init) => {
      if (path === '/credit-cards/k1' && init?.method === 'PUT') return json(200, nubankCard)
      if (path === '/credit-cards/k1') return json(200, { ...nubankCard, invoices: [] })
      return undefined
    })
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Editar cartão' })).toBeInTheDocument()
    const limit = await screen.findByLabelText('Limite')
    expect(limit).toHaveValue('5.000,00')
    expect(screen.getByText('Mudar os dias vale só para as faturas criadas depois.')).toBeInTheDocument()
    await user.clear(limit)
    await user.type(limit, '6.000,00')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    await vi.waitFor(() => expect(fetchMock.mock.calls.some(([input, init]) =>
      String(input) === '/api/v1/credit-cards/k1' && init?.method === 'PUT')).toBe(true))
    const put = fetchMock.mock.calls.find(([input, init]) =>
      String(input) === '/api/v1/credit-cards/k1' && init?.method === 'PUT')
    expect(bodyOf(put?.[1])).toEqual({ name: 'Nubank', brand: 'MASTERCARD', creditLimit: '6000.00', closingDay: 3,
      dueDay: 10 })
  })
})
