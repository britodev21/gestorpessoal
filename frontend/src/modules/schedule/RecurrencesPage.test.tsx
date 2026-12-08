import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, type Handler } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import type { Recurrence } from '../../services/types'
import { moradia, salario } from '../categories/categoryFixtures'
import { academiaEncerrada, internetMensal, salarioMensal } from './recurrenceFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

function api(rules: Recurrence[]): Handler {
  return (path) => {
    if (path === '/recurrences') return json(200, rules)
    if (path === '/categories') return json(200, [moradia, salario])
    return undefined
  }
}

describe('RecurrencesPage', () => {
  it('lista as ativas com a agenda e a próxima, e as encerradas recolhidas', async () => {
    renderApp('/previstos/recorrencias', api([internetMensal, salarioMensal, academiaEncerrada]))
    const user = userEvent.setup()

    const list = await screen.findByRole('list', { name: 'Recorrências' })
    const internet = within(list).getByRole('link', { name: /Internet/ })
    expect(internet).toHaveAttribute('href', '/previstos/recorrencias/r1')
    expect(internet).toHaveTextContent('Todo mês, dia 5')
    expect(internet).toHaveTextContent('Próxima: 05/03/2027')
    expect(internet).toHaveTextContent(/R\$\s120,00/)
    expect(internet).toHaveTextContent('A pagar')
    expect(within(list).getByRole('link', { name: /Salário/ })).toHaveTextContent('A receber')
    expect(within(list).queryByRole('link', { name: /Academia/ })).not.toBeInTheDocument()

    await user.click(screen.getByText('Encerradas (1)'))
    const ended = screen.getByRole('list', { name: 'Recorrências encerradas' })
    expect(within(ended).getByRole('link', { name: /Academia/ })).toHaveTextContent('Sem próximas')

    const nav = screen.getByRole('navigation', { name: 'Seções de A pagar e receber' })
    expect(within(nav).getByRole('link', { name: 'Recorrências' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('link', { name: 'Nova recorrência' })).toHaveAttribute('href', '/previstos/recorrencias/nova')
  })

  it('regra com fim à frente e tudo já gerado continua entre as ativas; com o fim passado, encerrada', async () => {
    const parcelado = { ...salarioMensal, id: 'r4', description: 'Bolsa', endDate: '2099-01-20', nextOccurrence: null }
    const terminada = { ...internetMensal, id: 'r5', description: 'Revista', endDate: '2020-01-20', nextOccurrence: null }
    renderApp('/previstos/recorrencias', api([parcelado, terminada]))
    const user = userEvent.setup()

    const list = await screen.findByRole('list', { name: 'Recorrências' })
    expect(within(list).getByRole('link', { name: /Bolsa/ })).toHaveTextContent('Até 20/01/2099')
    expect(within(list).queryByRole('link', { name: /Revista/ })).not.toBeInTheDocument()
    await user.click(screen.getByText('Encerradas (1)'))
    expect(within(screen.getByRole('list', { name: 'Recorrências encerradas' })).getByRole('link', { name: /Revista/ }))
      .toHaveTextContent('Sem próximas')
  })

  it('lista vazia explica para que serve', async () => {
    renderApp('/previstos/recorrencias', api([]))

    expect(await screen.findByText('Nenhuma recorrência ainda.')).toBeInTheDocument()
    expect(screen.queryByText(/Encerradas/)).not.toBeInTheDocument()
  })
})
