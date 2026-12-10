import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Agenda } from '../../services/types'
import { callsTo, json } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import { moradia, salario } from '../categories/categoryFixtures'
import { aluguel, faturaFevereiro, internet } from './scheduleFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

/** Janeiro/2027 visto em 15/01: o Aluguel atrasado (10/01), a Internet e uma fatura que vencem hoje. */
const january: Agenda = {
  month: '2027-01',
  today: '2027-01-15',
  entries: [
    { ...aluguel, status: 'OVERDUE', dueDate: '2027-01-10' },
    { ...internet, status: 'PENDING', paidAmount: '0.00', remainingAmount: '100.00', dueDate: '2027-01-15' },
    { ...faturaFevereiro, id: 'e8', description: 'Fatura Nubank — janeiro/2027', dueDate: '2027-01-15' },
  ],
  projection: [
    { date: '2027-01-15', balance: '5540.00' },
    { date: '2027-01-16', balance: '5540.00' },
  ],
}

function api() {
  return (path: string) => {
    if (path === '/agenda') return json(200, january)
    if (path === '/agenda?month=2026-12') return json(200, { ...january, month: '2026-12', entries: [], projection: [] })
    if (path === '/categories') return json(200, [moradia, salario])
    return undefined
  }
}

describe('AgendaPage', () => {
  it('opens on today with the projected balance and the day entries', async () => {
    renderApp('/previstos/agenda', api())

    expect(await screen.findByRole('heading', { name: 'Sexta, 15 de janeiro' })).toBeInTheDocument()
    expect(screen.getByText(/Saldo previsto no fim do dia/)).toHaveTextContent(/R\$\s5\.540,00/)
    const day = screen.getByRole('list', { name: 'Lançamentos do dia' })
    const items = within(day).getAllByRole('listitem')
    expect(items).toHaveLength(2)
    expect(within(items[0]).getByRole('link', { name: 'Pagar Internet' })).toHaveAttribute('href', '/previstos/quitar?ids=e3')
    expect(within(items[1]).getByRole('link', { name: /^Fatura Nubank/ }))
      .toHaveAttribute('href', '/cartoes/k1/faturas/2027-01')
    expect(screen.getByRole('link', { name: 'Agenda' })).toHaveAttribute('aria-current', 'page')
  })

  it('shows another day when it is chosen', async () => {
    renderApp('/previstos/agenda', api())
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: /^10 de janeiro/ }))

    expect(screen.getByRole('heading', { name: 'Domingo, 10 de janeiro' })).toBeInTheDocument()
    expect(screen.queryByText(/Saldo previsto no fim do dia/)).not.toBeInTheDocument()
    const items = within(screen.getByRole('list', { name: 'Lançamentos do dia' })).getAllByRole('listitem')
    expect(items[0]).toHaveTextContent('Aluguel')
    expect(items[0]).toHaveTextContent('Atrasado')
    expect(within(items[0]).getByRole('link', { name: 'Pagar Aluguel' })).toHaveAttribute('href', '/previstos/quitar?ids=e1')
  })

  it('says when a day has nothing', async () => {
    renderApp('/previstos/agenda', api())
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: /^5 de janeiro/ }))

    expect(screen.getByText('Nada neste dia.')).toBeInTheDocument()
  })

  it('goes to the previous month', async () => {
    const fetchMock = renderApp('/previstos/agenda', api())
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Mês anterior' }))

    expect(await screen.findByRole('heading', { name: 'dezembro de 2026' })).toBeInTheDocument()
    expect(callsTo(fetchMock, '/agenda?month=2026-12')).toHaveLength(1)
  })
})
