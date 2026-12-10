import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, type Handler } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { bancoAntigo, carteira, nubank } from '../accounts/accountFixtures'
import { antiga, moradia, salario } from '../categories/categoryFixtures'
import { geladeiraDetalhe, geladeiraParcela2 } from './installmentFixtures'
import { internetJaneiro, internetMensal } from './recurrenceFixtures'
import { aluguel, entryPageOf, faturaFevereiro, internet, salarioPrevisto } from './scheduleFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

/** API falsa com contas, categorias e os lançamentos de exemplo; {@code extra} responde o resto. */
function api(extra: Handler = () => undefined): Handler {
  return (path, init) => {
    const response = extra(path, init)
    if (response) return response
    if (path === '/accounts') return json(200, [nubank, carteira, bancoAntigo])
    if (path === '/categories') return json(200, [moradia, salario, antiga])
    if (path === '/scheduled-entries/e1') return json(200, { ...aluguel, settlements: [] })
    if (path === '/scheduled-entries/e4') return json(200, { ...salarioPrevisto, settlements: [] })
    if (path === '/scheduled-entries/e9') return json(200, { ...faturaFevereiro, settlements: [] })
    if (path.startsWith('/scheduled-entries?')) return json(200, entryPageOf([]))
    return undefined
  }
}

function calls(fetchMock: ReturnType<typeof renderApp>, method: string, url: string) {
  return fetchMock.mock.calls.filter(([input, init]) => String(input) === url && init?.method === method)
}

describe('ScheduledEntryFormPage', () => {
  it('shows the invoice entry without a form (decisão 77)', async () => {
    renderApp('/previstos/e9', api())

    expect(await screen.findByText('Este lançamento é a fatura do cartão e acompanha as compras.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver fatura' })).toHaveAttribute('href', '/cartoes/k1/faturas/2027-02')
    expect(screen.queryByRole('button', { name: 'Salvar' })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Valor')).not.toBeInTheDocument()
  })

  it('cria um a pagar e volta para a lista', async () => {
    const fetchMock = renderApp('/previstos/novo', api((path, init) =>
      path === '/scheduled-entries' && init?.method === 'POST' ? json(201, aluguel) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Novo a pagar' })).toBeInTheDocument()
    await user.type(await screen.findByLabelText('Descrição'), 'Aluguel')
    await user.type(screen.getByLabelText('Valor'), '1.500,00')
    fireEvent.change(screen.getByLabelText('Vencimento'), { target: { value: '2026-12-10' } })
    await user.selectOptions(screen.getByLabelText('Categoria'), 'c1')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByRole('heading', { name: 'A pagar e receber' })).toBeInTheDocument()
    expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/scheduled-entries')[0][1])).toEqual({
      direction: 'OUT', description: 'Aluguel', amount: '1500.00', dueDate: '2026-12-10', issueDate: null,
      categoryId: 'c1', accountId: null, notes: null,
    })
  })

  it('?direcao=IN mostra só categorias de receita', async () => {
    renderApp('/previstos/novo?direcao=IN', api())

    expect(await screen.findByRole('heading', { name: 'Novo a receber' })).toBeInTheDocument()
    expect(await screen.findByRole('radio', { name: 'A receber' })).toBeChecked()
    const category = screen.getByLabelText('Categoria')
    expect(within(category).getByRole('option', { name: 'Salário' })).toBeInTheDocument()
    expect(within(category).queryByRole('option', { name: 'Moradia' })).not.toBeInTheDocument()
  })

  it('edita sem mudar a direção', async () => {
    const fetchMock = renderApp('/previstos/e1', api((path, init) =>
      path === '/scheduled-entries/e1' && init?.method === 'PUT' ? json(200, aluguel) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Editar a pagar' })).toBeInTheDocument()
    const description = await screen.findByLabelText('Descrição')
    await waitFor(() => expect(description).toHaveValue('Aluguel'))
    expect(screen.getByRole('radio', { name: 'A pagar' })).toBeDisabled()
    expect(screen.getByLabelText('Conta prevista')).toHaveValue('a1')
    await user.clear(description)
    await user.type(description, 'Aluguel novo')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    await screen.findByRole('heading', { name: 'A pagar e receber' })
    expect(bodyOf(calls(fetchMock, 'PUT', '/api/v1/scheduled-entries/e1')[0][1])).toMatchObject({
      direction: 'OUT', description: 'Aluguel novo', amount: '1500.00', accountId: 'a1',
    })
  })

  it('mostra as quitações, o quitado e o que falta, com link para a movimentação', async () => {
    renderApp('/previstos/e3', api((path) => path === '/scheduled-entries/e3'
      ? json(200, {
        ...internet,
        settlements: [{
          transactionId: 't9', date: '2026-12-02', accountId: 'a1', amount: '40.00', interestAmount: '0.00',
          discountAmount: '0.00', status: 'POSTED',
        }],
      })
      : undefined))

    const section = await screen.findByRole('region', { name: 'Quitações' })
    expect(section).toHaveTextContent(/Quitado: R\$\s40,00/)
    expect(section).toHaveTextContent(/Falta: R\$\s60,00/)
    const link = within(section).getByRole('link', { name: /02\/12\/2026/ })
    expect(link).toHaveAttribute('href', '/movimentacoes/t9')
    expect(link).toHaveTextContent(/Nubank · R\$\s40,00/)
  })

  it('cancela com motivo', async () => {
    const fetchMock = renderApp('/previstos/e1', api((path, init) =>
      path === '/scheduled-entries/e1/cancel' && init?.method === 'POST'
        ? json(200, { ...aluguel, status: 'CANCELED' }) : undefined))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Cancelar lançamento' }))
    await user.click(screen.getByRole('button', { name: 'Confirmar cancelamento' }))
    expect(await screen.findByText('Informe o motivo.')).toBeInTheDocument()

    await user.type(screen.getByLabelText('Motivo do cancelamento'), 'Mudei de casa')
    await user.click(screen.getByRole('button', { name: 'Confirmar cancelamento' }))

    await screen.findByRole('heading', { name: 'A pagar e receber' })
    expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/scheduled-entries/e1/cancel')[0][1]))
      .toEqual({ reason: 'Mudei de casa' })
  })

  it('quitado fica só para leitura e sem cancelar', async () => {
    renderApp('/previstos/e4', api())

    expect(await screen.findByRole('heading', { name: 'Lançamento quitado' })).toBeInTheDocument()
    expect(await screen.findByLabelText('Descrição')).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Salvar' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Cancelar lançamento' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Registrar recebimento' })).not.toBeInTheDocument()
  })

  it('"Registrar pagamento" leva à quitação deste lançamento', async () => {
    renderApp('/previstos/e1', api())

    expect(await screen.findByRole('link', { name: 'Registrar pagamento' })).toHaveAttribute('href', '/previstos/quitar?ids=e1')
  })

  it('o lançamento gerado mostra a recorrência de onde veio', async () => {
    renderApp('/previstos/e10', api((path) => {
      if (path === '/scheduled-entries/e10') return json(200, { ...internetJaneiro, settlements: [] })
      if (path === '/recurrences/r1') return json(200, { ...internetMensal, entries: [] })
      return undefined
    }))

    expect(await screen.findByRole('link', { name: 'Gerado pela recorrência Internet' }))
      .toHaveAttribute('href', '/previstos/recorrencias/r1')
  })

  it('a parcela mostra o parcelamento de onde veio', async () => {
    renderApp('/previstos/e22', api((path) => {
      if (path === '/scheduled-entries/e22') return json(200, { ...geladeiraParcela2, settlements: [] })
      if (path === '/installment-plans/p1') return json(200, geladeiraDetalhe)
      return undefined
    }))

    expect(await screen.findByRole('link', { name: 'Parcela 2 de 3 de Geladeira' }))
      .toHaveAttribute('href', '/previstos/parcelamentos/p1')
  })

  it('o lançamento manual não mostra origem', async () => {
    renderApp('/previstos/e1', api())

    await screen.findByRole('link', { name: 'Registrar pagamento' })
    expect(screen.queryByText(/Gerado pela recorrência|Parcela \d+ de/)).not.toBeInTheDocument()
  })
})
