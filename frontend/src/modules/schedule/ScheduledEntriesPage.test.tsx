import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, type Handler } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import { addDays } from '../../services/dates'
import type { EntryPage } from '../../services/types'
import { todayInCampoGrande } from '../accounts/accountFixtures'
import { antiga, moradia, salario } from '../categories/categoryFixtures'
import { internetJaneiro } from './recurrenceFixtures'
import { aluguel, entryPageOf, faturaFevereiro, internet, luz, salarioPrevisto } from './scheduleFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

/** API falsa: categorias fixas; a lista de lançamentos vem de {@code entries}. */
function api(entries: (path: string) => EntryPage): Handler {
  return (path) => {
    if (path === '/categories') return json(200, [moradia, salario, antiga])
    if (path.startsWith('/scheduled-entries?')) return json(200, entries(path))
    return undefined
  }
}

function entryRequests(fetchMock: ReturnType<typeof renderApp>): string[] {
  return fetchMock.mock.calls.map(([input]) => String(input)).filter((url) => url.startsWith('/api/v1/scheduled-entries?'))
}

/** Os parâmetros do último pedido da lista. */
function lastQuery(fetchMock: ReturnType<typeof renderApp>): URLSearchParams {
  return new URL(entryRequests(fetchMock).at(-1) ?? '', 'http://app').searchParams
}

describe('ScheduledEntriesPage', () => {
  it('links the invoice entry to its invoice', async () => {
    renderApp('/previstos', api(() => entryPageOf([faturaFevereiro])))

    const link = await screen.findByRole('link', { name: /Fatura Nubank — fevereiro\/2027/ })
    expect(link).toHaveAttribute('href', '/cartoes/k1/faturas/2027-02')
    expect(link).toHaveTextContent('Fatura do cartão')
  })

  it('mostra os abertos a pagar com etiquetas e totais', async () => {
    const fetchMock = renderApp('/previstos', api(() => entryPageOf([luz, aluguel, internet])))

    const list = await screen.findByRole('list', { name: 'Lançamentos' })
    expect(within(list).getByRole('link', { name: /Luz/ })).toHaveTextContent('Atrasado')
    expect(within(list).getByRole('link', { name: /Aluguel/ })).toHaveTextContent('Pendente')
    const partial = within(list).getByRole('link', { name: /Internet/ })
    expect(partial).toHaveTextContent('Parcial')
    expect(partial).toHaveTextContent(/Falta R\$\s60,00/)
    expect(within(list).getByRole('link', { name: /Aluguel/ })).toHaveAttribute('href', '/previstos/e1')
    const totals = screen.getByRole('region', { name: 'Totais' })
    expect(within(totals).getByText('Em aberto').parentElement).toHaveTextContent(/R\$\s1\.760,00/)
    expect(within(totals).getByText('Atrasado').parentElement).toHaveTextContent(/R\$\s200,00/)
    expect(entryRequests(fetchMock)[0]).toContain('direction=OUT&situation=OPEN')
  })

  it('troca de aba pela URL e pelo clique', async () => {
    const fetchMock = renderApp('/previstos?direcao=IN', api(() => entryPageOf([])))
    const user = userEvent.setup()

    expect(await screen.findByRole('tab', { name: 'A receber' })).toHaveAttribute('aria-selected', 'true')
    await waitFor(() => expect(entryRequests(fetchMock)[0]).toContain('direction=IN'))

    await user.click(screen.getByRole('tab', { name: 'A pagar' }))

    await waitFor(() => expect(entryRequests(fetchMock).at(-1)).toContain('direction=OUT'))
    expect(screen.getByRole('link', { name: 'Novo a pagar' })).toHaveAttribute('href', '/previstos/novo?direcao=OUT')
  })

  it('filtra quitados e mostra "Recebido" na aba a receber', async () => {
    const fetchMock = renderApp('/previstos?direcao=IN&situacao=quitados', api(() => entryPageOf([salarioPrevisto])))

    const list = await screen.findByRole('list', { name: 'Lançamentos' })
    expect(within(list).getByRole('link', { name: /Salário/ })).toHaveTextContent('Recebido')
    expect(screen.getByLabelText('Situação')).toHaveValue('quitados')
    expect(entryRequests(fetchMock)[0]).toContain('direction=IN&situation=PAID')
    expect(screen.queryByRole('checkbox')).not.toBeInTheDocument()
  })

  it('seleciona dois e vai para a quitação', async () => {
    renderApp('/previstos', api(() => entryPageOf([luz, aluguel, internet])))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('checkbox', { name: 'Selecionar Aluguel' }))
    await user.click(screen.getByRole('checkbox', { name: 'Selecionar Luz' }))

    expect(screen.getByRole('link', { name: 'Pagar selecionados' })).toHaveAttribute('href', '/previstos/quitar?ids=e2,e1')
  })

  it('lista vazia', async () => {
    renderApp('/previstos?periodo=tudo', api(() => entryPageOf([], { totals: { open: '0.00', overdue: '0.00' } })))

    expect(await screen.findByText('Nada por aqui.')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Pagar selecionados' })).not.toBeInTheDocument()
  })

  describe('período', () => {
    it('lists what is due in the next 30 days by default, with the overdue ones', async () => {
      const fetchMock = renderApp('/previstos', api(() => entryPageOf([luz, aluguel])))

      const period = await screen.findByRole('group', { name: 'Período' })
      expect(within(period).getByRole('button', { name: '30 dias' })).toHaveAttribute('aria-pressed', 'true')
      expect(within(period).getByRole('button', { name: '7 dias' })).toHaveAttribute('aria-pressed', 'false')
      expect(lastQuery(fetchMock).get('to')).toBe(addDays(todayInCampoGrande(), 30))
      // Sem início: o atrasado de qualquer data continua na lista.
      expect(lastQuery(fetchMock).has('from')).toBe(false)
    })

    it('switches to 7 days and to everything', async () => {
      const fetchMock = renderApp('/previstos', api(() => entryPageOf([aluguel])))
      const user = userEvent.setup()

      await user.click(await screen.findByRole('button', { name: '7 dias' }))
      await waitFor(() => expect(lastQuery(fetchMock).get('to')).toBe(addDays(todayInCampoGrande(), 7)))
      expect(screen.getByRole('button', { name: '7 dias' })).toHaveAttribute('aria-pressed', 'true')

      await user.click(screen.getByRole('button', { name: 'Tudo' }))
      await waitFor(() => expect(lastQuery(fetchMock).has('to')).toBe(false))
    })

    it('has no period on overdue or paid', async () => {
      const fetchMock = renderApp('/previstos?situacao=quitados&periodo=7', api(() => entryPageOf([salarioPrevisto])))

      await screen.findByRole('list', { name: 'Lançamentos' })
      expect(lastQuery(fetchMock).has('to')).toBe(false)
      expect(screen.queryByRole('group', { name: 'Período' })).not.toBeInTheDocument()
    })

    it('falls back to 30 days on an unknown period', async () => {
      const fetchMock = renderApp('/previstos?periodo=99', api(() => entryPageOf([aluguel])))

      await screen.findByRole('list', { name: 'Lançamentos' })
      expect(lastQuery(fetchMock).get('to')).toBe(addDays(todayInCampoGrande(), 30))
    })

    it('says nothing is due in the period and offers to see everything', async () => {
      const fetchMock = renderApp('/previstos', api(() => entryPageOf([], { totals: { open: '0.00', overdue: '0.00' } })))
      const user = userEvent.setup()

      expect(await screen.findByText('Nada vence nos próximos 30 dias.')).toBeInTheDocument()
      await user.click(screen.getByRole('button', { name: 'Ver tudo' }))

      await waitFor(() => expect(lastQuery(fetchMock).has('to')).toBe(false))
      expect(await screen.findByText('Nada por aqui.')).toBeInTheDocument()
    })

    it('clears the selection when the period changes', async () => {
      renderApp('/previstos', api(() => entryPageOf([luz, aluguel])))
      const user = userEvent.setup()

      await user.click(await screen.findByRole('checkbox', { name: 'Selecionar Aluguel' }))
      expect(screen.getByRole('link', { name: 'Pagar selecionados' })).toBeInTheDocument()
      await user.click(screen.getByRole('button', { name: '7 dias' }))

      await waitFor(() => expect(screen.queryByRole('link', { name: 'Pagar selecionados' })).not.toBeInTheDocument())
    })
  })

  it('mostra a navegação das três partes, com Lançamentos marcado', async () => {
    renderApp('/previstos', api(() => entryPageOf([aluguel])))

    const nav = await screen.findByRole('navigation', { name: 'Seções de A pagar e receber' })
    expect(within(nav).getByRole('link', { name: 'Lançamentos' })).toHaveAttribute('aria-current', 'page')
    expect(within(nav).getByRole('link', { name: 'Recorrências' })).toHaveAttribute('href', '/previstos/recorrencias')
    expect(within(nav).getByRole('link', { name: 'Parcelamentos' })).toHaveAttribute('href', '/previstos/parcelamentos')
  })

  it('marca o lançamento gerado por recorrência', async () => {
    renderApp('/previstos', api(() => entryPageOf([internetJaneiro, aluguel])))

    const list = await screen.findByRole('list', { name: 'Lançamentos' })
    expect(within(within(list).getByRole('link', { name: /Internet/ })).getByRole('img', { name: 'Recorrente' }))
      .toBeInTheDocument()
    expect(within(within(list).getByRole('link', { name: /Aluguel/ })).queryByRole('img', { name: 'Recorrente' }))
      .not.toBeInTheDocument()
  })
})
