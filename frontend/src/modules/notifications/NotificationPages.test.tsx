import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import type { Category, NotificationInbox, NotificationPreferences, SpendingLimit } from '../../services/types'
import { moradia, salario } from '../categories/categoryFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const inbox: NotificationInbox = {
  unreadCount: 2,
  items: [
    { id: 'n1', type: 'DUE_TODAY', title: 'Internet vence hoje', body: 'R$ 120,00 · vence 15/01/2027',
      link: '/previstos/e1', read: false, createdAt: '2027-01-15T11:00:00Z' },
    { id: 'n2', type: 'SPENDING_LIMIT', title: 'Alimentação: 82% do limite do mês',
      body: 'R$ 820,00 de R$ 1.000,00 em janeiro', link: '/movimentacoes?mes=2027-01', read: false,
      createdAt: '2027-01-15T11:00:00Z' },
    { id: 'n3', type: 'INVOICE_SUMMARY', title: 'Fatura do Nubank: R$ 230,00 até agora', body: 'fecha 03/02 · vence 10/02',
      link: '/cartoes/k1/faturas/2027-02', read: true, createdAt: '2027-01-12T11:00:00Z' },
  ],
}

function notifications(data: NotificationInbox, onWrite: (path: string, init?: RequestInit) => Response | undefined = () => undefined) {
  return (path: string, init?: RequestInit) => {
    if (init?.method && init.method !== 'GET') return onWrite(path, init)
    if (path === '/notifications') return json(200, data)
    if (path === '/notifications/unread-count') return json(200, { count: data.unreadCount })
    return undefined
  }
}

describe('NotificationsPage (/notificacoes)', () => {
  it('splits the new notices from the earlier ones and shows the count on the bell', async () => {
    renderApp('/notificacoes', notifications(inbox))

    const fresh = await screen.findByRole('list', { name: 'Novas' })
    expect(within(fresh).getAllByRole('listitem')).toHaveLength(2)
    expect(within(fresh).getByRole('link', { name: /Internet vence hoje/ })).toHaveAttribute('href', '/previstos/e1')
    expect(fresh).toHaveTextContent('R$ 120,00 · vence 15/01/2027')
    const earlier = screen.getByRole('list', { name: 'Anteriores' })
    expect(earlier).toHaveTextContent('Fatura do Nubank: R$ 230,00 até agora')
    const bells = await screen.findAllByRole('link', { name: /^Notificações\s?, 2 não lidas$/ })
    bells.forEach((bell) => expect(bell).toHaveAttribute('href', '/notificacoes'))
    expect(screen.getByRole('link', { name: 'Preferências' })).toHaveAttribute('href', '/notificacoes/preferencias')
  })

  it('opening a notice marks it as read; all can be marked at once', async () => {
    const user = userEvent.setup()
    const fetchMock = renderApp('/notificacoes', notifications(inbox, (path) =>
      path.startsWith('/notifications/') ? new Response(null, { status: 204 }) : undefined))

    await user.click(await screen.findByRole('button', { name: 'Marcar todas como lidas' }))
    await waitFor(() => expect(fetchMock.mock.calls.some(([url, init]) =>
      String(url).endsWith('/notifications/read-all') && init?.method === 'POST')).toBe(true))

    await user.click(screen.getByRole('link', { name: /Internet vence hoje/ }))
    await waitFor(() => expect(fetchMock.mock.calls.some(([url, init]) =>
      String(url).endsWith('/notifications/n1/read') && init?.method === 'POST')).toBe(true))
  })

  it('says when there is nothing yet', async () => {
    renderApp('/notificacoes', notifications({ unreadCount: 0, items: [] }))

    expect(await screen.findByText('Nenhum aviso por enquanto.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Marcar todas como lidas' })).not.toBeInTheDocument()
  })
})

const defaults: NotificationPreferences = {
  dueEnabled: true, dueDaysBefore: 3, invoiceSummaryEnabled: true, invoiceSummaryEveryDays: 3, spendingEnabled: true,
  emailEnabled: false,
}
const alimentacao: Category = { ...moradia, id: 'c4', name: 'Alimentação' }
const limits: SpendingLimit[] = [
  { id: 'l1', categoryId: null, categoryName: null, amount: '3000.00', spent: '820.00', percent: 27 },
  { id: 'l2', categoryId: 'c4', categoryName: 'Alimentação', amount: '1000.00', spent: '820.00', percent: 82 },
]

function settings(onWrite: (path: string, init?: RequestInit) => Response | undefined = () => undefined) {
  return (path: string, init?: RequestInit) => {
    if (init?.method && init.method !== 'GET') return onWrite(path, init)
    if (path === '/notifications/preferences') return json(200, defaults)
    if (path === '/spending-limits') return json(200, limits)
    if (path === '/categories') return json(200, [moradia, alimentacao, salario])
    if (path === '/notifications/unread-count') return json(200, { count: 0 })
    return undefined
  }
}

describe('NotificationPreferencesPage (/notificacoes/preferencias)', () => {
  it('saves what the person wants to receive', async () => {
    const user = userEvent.setup()
    const fetchMock = renderApp('/notificacoes/preferencias', settings((path, init) =>
      path === '/notifications/preferences' ? json(200, bodyOf(init)) : undefined))

    const days = await screen.findByLabelText('Dias de antecedência')
    expect(days).toHaveValue('3')
    expect(screen.getByLabelText('Avisar vencimentos')).toBeChecked()
    expect(screen.getByLabelText('Receber também por e-mail (um resumo por dia)')).not.toBeChecked()
    await user.clear(days)
    await user.type(days, '5')
    await user.clear(screen.getByLabelText('A cada quantos dias'))
    await user.type(screen.getByLabelText('A cada quantos dias'), '7')
    await user.click(screen.getByLabelText('Receber também por e-mail (um resumo por dia)'))
    await user.click(screen.getByRole('button', { name: 'Salvar preferências' }))

    expect(await screen.findByText('Preferências salvas.')).toBeInTheDocument()
    const put = fetchMock.mock.calls.find(([url, init]) =>
      String(url).endsWith('/notifications/preferences') && init?.method === 'PUT')
    expect(bodyOf(put?.[1])).toEqual({ ...defaults, dueDaysBefore: 5, invoiceSummaryEveryDays: 7, emailEnabled: true })
  })

  it('checks the ranges before saving', async () => {
    const user = userEvent.setup()
    renderApp('/notificacoes/preferencias', settings())

    const days = await screen.findByLabelText('Dias de antecedência')
    await user.clear(days)
    await user.type(days, '16')
    await user.click(screen.getByRole('button', { name: 'Salvar preferências' }))

    expect(await screen.findByText('Use de 0 a 15 dias.')).toBeInTheDocument()
  })

  it('lists, adds and removes the spending limits', async () => {
    const user = userEvent.setup()
    const fetchMock = renderApp('/notificacoes/preferencias', settings((path) => {
      if (path === '/spending-limits') {
        return json(201, { id: 'l3', categoryId: 'c1', categoryName: 'Moradia', amount: '2000.00', spent: '0.00', percent: 0 })
      }
      if (path === '/spending-limits/l2') return new Response(null, { status: 204 })
      return undefined
    }))

    const list = await screen.findByRole('list', { name: 'Limites do mês' })
    const rows = within(list).getAllByRole('listitem')
    expect(rows[0]).toHaveTextContent('Total do mês')
    expect(rows[0]).toHaveTextContent(/R\$\s820,00 de R\$\s3\.000,00 \(27%\)/)
    expect(rows[1]).toHaveTextContent('Alimentação')
    const categoryOptions = within(screen.getByLabelText('Categoria do limite')).getAllByRole('option')
      .map((option) => option.textContent)
    expect(categoryOptions).toEqual(['Moradia'])

    await user.type(screen.getByLabelText('Valor do limite'), '2000')
    await user.click(screen.getByRole('button', { name: 'Adicionar limite' }))
    await user.click(screen.getByRole('button', { name: 'Remover limite de Alimentação' }))

    await waitFor(() => {
      const post = fetchMock.mock.calls.find(([url, init]) => String(url).endsWith('/spending-limits') && init?.method === 'POST')
      expect(bodyOf(post?.[1])).toEqual({ categoryId: 'c1', amount: '2000.00' })
      expect(fetchMock.mock.calls.some(([url, init]) =>
        String(url).endsWith('/spending-limits/l2') && init?.method === 'DELETE')).toBe(true)
    })
  })
})
