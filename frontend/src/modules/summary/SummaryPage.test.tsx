import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, type Handler } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import type { Summary } from '../../services/types'
import { moradia, salario } from '../categories/categoryFixtures'
import { mercado, pageOf } from '../transactions/transactionFixtures'
import { alimentacao, december, emptyMonth, january, today, week } from './summaryFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

/** Responde o Resumo pelo período e pela data pedidos; o resto é a API falsa de sempre. */
function byQuery(query: URLSearchParams): Summary {
  if (query.get('period') === 'DAY') return today
  if (query.get('period') === 'WEEK') return week
  return query.get('date') === '2026-12-31' ? december : january
}

function api(pick: (query: URLSearchParams) => Summary = byQuery): Handler {
  return (path) => {
    if (path === '/categories') return json(200, [moradia, salario, alimentacao])
    if (path.startsWith('/summary?')) return json(200, pick(new URLSearchParams(path.split('?')[1])))
    if (path.startsWith('/transactions?')) return json(200, pageOf([mercado]))
    return undefined
  }
}

function requests(fetchMock: ReturnType<typeof renderApp>, prefix: string): URLSearchParams[] {
  return fetchMock.mock.calls.map(([input]) => String(input))
    .filter((url) => url.startsWith(`/api/v1${prefix}?`))
    .map((url) => new URL(url, 'http://app').searchParams)
}

function lastSummary(fetchMock: ReturnType<typeof renderApp>): URLSearchParams {
  return requests(fetchMock, '/summary').at(-1) ?? new URLSearchParams()
}

function tile(name: string): HTMLElement {
  const label = within(screen.getByRole('region', { name: 'Números do período' })).getByText(name)
  return label.parentElement as HTMLElement
}

describe('SummaryPage', () => {
  it('shows the month by default, with the change against the whole previous month', async () => {
    const fetchMock = renderApp('/resumo', api())

    expect(await screen.findByRole('heading', { name: 'Resumo' })).toBeInTheDocument()
    expect(await screen.findByText('janeiro de 2027')).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Mês' })).toHaveAttribute('aria-selected', 'true')
    expect(tile('Entrou')).toHaveTextContent(/R\$\s5\.000,00/)
    expect(tile('Entrou')).toHaveTextContent('↑ 25%')
    expect(tile('Saiu')).toHaveTextContent(/R\$\s580,00/)
    expect(tile('Saiu')).toHaveTextContent('↓ 20%')
    expect(screen.getByText('Comparado com dezembro de 2026')).toBeInTheDocument()
    expect(tile('Sobrou')).toHaveTextContent(/R\$\s4\.420,00/)
    const rows = within(await screen.findByRole('list', { name: 'Onde foi o dinheiro' })).getAllByRole('listitem')
    expect(rows[0]).toHaveTextContent(/Alimentação.*R\$\s380,00.*66%/)
    expect(rows[1]).toHaveTextContent(/Moradia.*R\$\s200,00.*34%/)
    expect(lastSummary(fetchMock).get('period')).toBe('MONTH')
    expect(lastSummary(fetchMock).has('date')).toBe(false)
  })

  it('switches to the week and to the day, which lists what was spent', async () => {
    const fetchMock = renderApp('/resumo', api())
    const user = userEvent.setup()

    await user.click(await screen.findByRole('tab', { name: 'Semana' }))
    expect(await screen.findByText('11 a 17 de jan')).toBeInTheDocument()
    expect(lastSummary(fetchMock).get('period')).toBe('WEEK')
    expect(tile('Saiu')).toHaveTextContent('↑ 90%')
    expect(screen.getByText('Comparado com a semana anterior')).toBeInTheDocument()

    await user.click(screen.getByRole('tab', { name: 'Dia' }))
    expect(await screen.findByText('Hoje')).toBeInTheDocument()
    expect(lastSummary(fetchMock).get('period')).toBe('DAY')
    // O dia anterior não teve gasto: não há com o que comparar, então nem selo nem legenda.
    expect(screen.queryByText(/^Comparado com/)).not.toBeInTheDocument()
    const spent = await screen.findByRole('list', { name: 'O que foi gasto' })
    expect(within(spent).getByRole('link', { name: /Mercado/ })).toHaveTextContent(/R\$\s230,00/)
    const listed = requests(fetchMock, '/transactions').at(-1)
    expect(listed?.get('from')).toBe('2027-01-15')
    expect(listed?.get('to')).toBe('2027-01-15')
    expect(listed?.get('type')).toBe('EXPENSE')
    expect(screen.queryByRole('group', { name: 'Gasto de cada dia' })).not.toBeInTheDocument()
  })

  it('keeps the view and the date in the URL', async () => {
    const fetchMock = renderApp('/resumo?visao=semana&data=2027-01-12', api())

    expect(await screen.findByText('11 a 17 de jan')).toBeInTheDocument()
    expect(lastSummary(fetchMock).get('period')).toBe('WEEK')
    expect(lastSummary(fetchMock).get('date')).toBe('2027-01-12')
  })

  it('walks back and forth and stops at the current period', async () => {
    const fetchMock = renderApp('/resumo', api())
    const user = userEvent.setup()

    expect(await screen.findByText('janeiro de 2027')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Próximo período' })).toBeDisabled()
    await user.click(screen.getByRole('button', { name: 'Período anterior' }))

    expect(await screen.findByText('dezembro de 2026')).toBeInTheDocument()
    expect(lastSummary(fetchMock).get('date')).toBe('2026-12-31')
    await user.click(screen.getByRole('button', { name: 'Próximo período' }))

    expect(await screen.findByText('janeiro de 2027')).toBeInTheDocument()
    expect(lastSummary(fetchMock).get('date')).toBe('2027-01-01')
  })

  it('shows the biggest day and the one picked in the chart', async () => {
    renderApp('/resumo', api())
    const user = userEvent.setup()

    const card = await screen.findByRole('region', { name: 'Gasto por dia' })
    expect(within(card).getByRole('status')).toHaveTextContent(/Maior gasto: 15\/01 · R\$\s300,00/)
    await user.click(within(card).getByRole('button', { name: /^06\/01/ }))

    expect(within(card).getByRole('status')).toHaveTextContent(/06\/01 · R\$\s200,00/)
    expect(within(card).getByRole('button', { name: /^06\/01/ })).toHaveAttribute('aria-pressed', 'true')
  })

  it('says when nothing was spent', async () => {
    renderApp('/resumo', api(() => emptyMonth))

    expect(await screen.findByText('Nenhum gasto neste período.')).toBeInTheDocument()
    expect(screen.queryByRole('group', { name: 'Gasto de cada dia' })).not.toBeInTheDocument()
  })
})
