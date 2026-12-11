import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { delayed, json, type Handler } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import type { TransactionPage } from '../../services/types'
import { bancoAntigo, carteira, nubank } from '../accounts/accountFixtures'
import { antiga, moradia, salario } from '../categories/categoryFixtures'
import {
  mercado, pageOf, pagamentoAluguel, pagamentoDuplo, salarioRecebido, saldoInicialCarteira, saldoInicialNubank, saque,
  uberCancelado,
} from './transactionFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

/** API falsa: contas e categorias fixas; a lista de movimentações vem de {@code transactions}. */
function api(transactions: (path: string) => TransactionPage): Handler {
  return (path) => {
    if (path === '/accounts') return json(200, [nubank, carteira, bancoAntigo])
    if (path === '/categories') return json(200, [moradia, salario, antiga])
    if (path.startsWith('/transactions?')) return json(200, transactions(path))
    return undefined
  }
}

function transactionRequests(fetchMock: ReturnType<typeof renderApp>): string[] {
  return fetchMock.mock.calls.map(([input]) => String(input)).filter((url) => url.startsWith('/api/v1/transactions?'))
}

describe('TransactionsPage', () => {
  it('mostra o mês com o resumo e as linhas', async () => {
    const fetchMock = renderApp('/movimentacoes?mes=2026-12', api(() => pageOf([mercado, salarioRecebido, saque])))

    const list = await screen.findByRole('list', { name: 'Movimentações do mês' })
    expect(screen.getByText('dezembro de 2026')).toBeInTheDocument()
    expect(screen.getByText('Receitas').parentElement).toHaveTextContent(/R\$\s5\.000,00/)
    expect(screen.getByText('Despesas').parentElement).toHaveTextContent(/R\$\s230,00/)
    expect(screen.getByText('Resultado').parentElement).toHaveTextContent(/R\$\s4\.770,00/)

    const expense = within(list).getByRole('link', { name: /Mercado/ })
    expect(expense).toHaveAttribute('href', '/movimentacoes/t1')
    expect(expense).toHaveTextContent(/−\sR\$\s230,00/)
    expect(expense).toHaveTextContent('Moradia')
    expect(expense).toHaveTextContent('04/12/2026')
    expect(within(list).getByRole('link', { name: /Salário/ })).toHaveTextContent(/\+\sR\$\s5\.000,00/)
    const transfer = within(list).getByRole('link', { name: /Saque/ })
    expect(transfer).toHaveTextContent('Nubank → Carteira')
    expect(transfer).not.toHaveTextContent(/[+−]\sR\$/)

    expect(transactionRequests(fetchMock)[0]).toContain('from=2026-12-01&to=2026-12-31')
    expect(transactionRequests(fetchMock)[0]).not.toContain('includeCanceled')
  })

  it('mostra o estorno como dinheiro que volta, com a categoria da compra', async () => {
    const estorno = { ...mercado, id: 'r1', type: 'REFUND' as const, amount: '20.00', description: 'Estorno: Mercado',
      paymentMethod: 'CREDIT_CARD' as const, refundedTransactionId: 't1' }
    renderApp('/movimentacoes?mes=2026-12', api(() => pageOf([estorno])))

    const row = await screen.findByRole('link', { name: /Estorno: Mercado/ })
    expect(row).toHaveTextContent(/\+\sR\$\s20,00/)
    expect(row).toHaveTextContent('Estorno · Moradia')
  })

  it('mostra o dinheiro de empréstimo com sinal de mais, sem ser receita', async () => {
    const dinheiro = { ...mercado, id: 'd1', type: 'LOAN_DISBURSEMENT' as const, categoryId: null, amount: '10000.00',
      description: 'Empréstimo recebido: Carro', paymentMethod: null }
    renderApp('/movimentacoes?mes=2026-12', api(() => pageOf([dinheiro])))

    const row = await screen.findByRole('link', { name: /Empréstimo recebido: Carro/ })
    expect(row).toHaveTextContent(/\+\sR\$\s10\.000,00/)
    expect(row).toHaveTextContent('Empréstimo recebido · Nubank')
  })

  it('mostra as canceladas só com o filtro', async () => {
    const fetchMock = renderApp('/movimentacoes?mes=2026-12', api((path) =>
      pageOf(path.includes('includeCanceled=true') ? [mercado, uberCancelado] : [mercado])))
    const user = userEvent.setup()

    const list = await screen.findByRole('list', { name: 'Movimentações do mês' })
    expect(within(list).queryByText('Uber')).not.toBeInTheDocument()

    await user.click(screen.getByRole('checkbox', { name: 'Mostrar canceladas' }))

    // a lista sai da tela enquanto o novo filtro carrega; a que volta é outra
    const canceled = await screen.findByRole('link', { name: /Uber/ })
    expect(screen.getByRole('list', { name: 'Movimentações do mês' })).toContainElement(canceled)
    expect(canceled).toHaveTextContent('Cancelada')
    expect(transactionRequests(fetchMock).at(-1)).toContain('includeCanceled=true')
  })

  it('recolhe os filtros atrás de um botão, que conta os filtros ativos', async () => {
    renderApp('/movimentacoes?mes=2026-12&conta=a1&canceladas=1', api(() => pageOf([mercado])))
    const user = userEvent.setup()

    const toggle = await screen.findByRole('button', { name: /^Filtros/ })
    expect(toggle).toHaveAttribute('aria-expanded', 'false')
    expect(toggle).toHaveTextContent('2')
    const filters = document.getElementById(toggle.getAttribute('aria-controls') ?? '')
    expect(filters).toHaveAccessibleName('Filtros')
    await user.click(toggle)

    expect(toggle).toHaveAttribute('aria-expanded', 'true')
  })

  it('navega para o mês anterior', async () => {
    const fetchMock = renderApp('/movimentacoes?mes=2026-12', api(() => pageOf([])))
    const user = userEvent.setup()

    await screen.findByText('Nenhuma movimentação neste mês.')
    await user.click(screen.getByRole('button', { name: 'Mês anterior' }))

    expect(await screen.findByText('novembro de 2026')).toBeInTheDocument()
    await waitFor(() => expect(transactionRequests(fetchMock).at(-1)).toContain('from=2026-11-01&to=2026-11-30'))
  })

  it('não mostra as linhas nem o resumo do mês anterior enquanto o novo carrega', async () => {
    renderApp('/movimentacoes?mes=2026-12', (path) => {
      if (path === '/accounts') return json(200, [nubank, carteira, bancoAntigo])
      if (path === '/categories') return json(200, [moradia, salario, antiga])
      if (path.includes('from=2026-11-01')) {
        return delayed(json(200, pageOf([saque], { totals: { income: '0.00', expense: '0.00' } })), 300)
      }
      if (path.startsWith('/transactions?')) return json(200, pageOf([mercado]))
      return undefined
    })
    const user = userEvent.setup()

    await screen.findByRole('link', { name: /Mercado/ })
    await user.click(screen.getByRole('button', { name: 'Mês anterior' }))

    expect(await screen.findByText('novembro de 2026')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /Mercado/ })).not.toBeInTheDocument()
    expect(screen.queryByText('Receitas')).not.toBeInTheDocument()
    expect(screen.getByText('Carregando movimentações…')).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: /Saque/ })).toBeInTheDocument()
  })

  it('não avança além do mês atual', async () => {
    renderApp('/movimentacoes', api(() => pageOf([])))

    expect(await screen.findByRole('button', { name: 'Próximo mês' })).toBeDisabled()
  })

  it('filtra por conta, inclusive vindo da URL', async () => {
    const fetchMock = renderApp('/movimentacoes?mes=2026-12&conta=a2', api(() => pageOf([saque])))
    const user = userEvent.setup()

    await screen.findByRole('list', { name: 'Movimentações do mês' })
    expect(transactionRequests(fetchMock)[0]).toContain('accountId=a2')
    expect(screen.getByLabelText('Conta')).toHaveValue('a2')

    await user.selectOptions(screen.getByLabelText('Conta'), 'a1')

    await waitFor(() => expect(transactionRequests(fetchMock).at(-1)).toContain('accountId=a1'))
  })

  it('carrega mais sem perder as linhas já carregadas', async () => {
    const fetchMock = renderApp('/movimentacoes?mes=2026-12', api((path) =>
      path.includes('page=1')
        ? pageOf([saque], { page: 1, totalPages: 2, totalItems: 3 })
        : pageOf([mercado, salarioRecebido], { totalPages: 2, totalItems: 3 })))
    const user = userEvent.setup()

    const list = await screen.findByRole('list', { name: 'Movimentações do mês' })
    await user.click(screen.getByRole('button', { name: 'Carregar mais' }))

    expect(await within(list).findByRole('link', { name: /Saque/ })).toBeInTheDocument()
    expect(within(list).getByRole('link', { name: /Mercado/ })).toBeInTheDocument()
    expect(transactionRequests(fetchMock).at(-1)).toContain('page=1')
    expect(screen.queryByRole('button', { name: 'Carregar mais' })).not.toBeInTheDocument()
  })

  it('mostra o saldo inicial numa linha neutra, com o sinal do próprio valor', async () => {
    renderApp('/movimentacoes?mes=2026-12', api(() => pageOf([saldoInicialNubank, saldoInicialCarteira])))

    const list = await screen.findByRole('list', { name: 'Movimentações do mês' })
    const [nubankRow, carteiraRow] = within(list).getAllByRole('link', { name: /Saldo inicial/ })
    expect(nubankRow).toHaveAttribute('href', '/movimentacoes/t0')
    expect(nubankRow).toHaveTextContent('01/12/2026 · Nubank')
    expect(nubankRow).toHaveTextContent(/R\$\s2\.000,00/)
    expect(nubankRow).not.toHaveTextContent(/[+−]\s?R\$/)
    expect(carteiraRow).toHaveTextContent(/-R\$\s150,50/)
  })

  it('a quitação mostra a categoria do lançamento', async () => {
    renderApp('/movimentacoes?mes=2026-12', api(() => pageOf([pagamentoAluguel])))

    const list = await screen.findByRole('list', { name: 'Movimentações do mês' })
    const row = within(list).getByRole('link', { name: /Aluguel de dezembro/ })
    expect(row).toHaveTextContent('Moradia · Nubank')
    expect(row).toHaveTextContent(/−\sR\$\s1\.500,00/)
  })

  it('quitação de vários mostra "2 lançamentos"', async () => {
    renderApp('/movimentacoes?mes=2026-12', api(() => pageOf([pagamentoDuplo])))

    const list = await screen.findByRole('list', { name: 'Movimentações do mês' })
    expect(within(list).getByRole('link', { name: /Contas de dezembro/ })).toHaveTextContent('2 lançamentos · Nubank')
  })

  it('filtra por saldo inicial', async () => {
    const fetchMock = renderApp('/movimentacoes?mes=2026-12', api(() => pageOf([])))
    const user = userEvent.setup()

    await screen.findByText('Nenhuma movimentação neste mês.')
    await user.selectOptions(screen.getByLabelText('Tipo'), 'Saldo inicial')

    await waitFor(() => expect(transactionRequests(fetchMock).at(-1)).toContain('type=OPENING_BALANCE'))
  })

  it('mostra o mês vazio e o atalho para lançar', async () => {
    renderApp('/movimentacoes?mes=2026-12', api(() => pageOf([], { totals: { income: '0.00', expense: '0.00' } })))

    expect(await screen.findByText('Nenhuma movimentação neste mês.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Nova movimentação' })).toHaveAttribute('href', '/movimentacoes/nova')
  })
})
