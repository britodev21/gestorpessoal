import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { delayed, json, type Handler } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import type { Account } from '../../services/types'
import { bancoAntigo, carteira, nubank, todayInCampoGrande } from '../accounts/accountFixtures'
import { antiga, moradia, salario } from '../categories/categoryFixtures'
import { mercado, pageOf, uberCancelado } from './transactionFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

/** API falsa com contas, categorias e as movimentações de exemplo; {@code extra} responde o resto. */
function api(extra: Handler = () => undefined, accounts: Account[] = [nubank, carteira, bancoAntigo]): Handler {
  return (path, init) => {
    const response = extra(path, init)
    if (response) return response
    if (path === '/accounts') return json(200, accounts)
    if (path === '/categories') return json(200, [moradia, salario, antiga])
    if (path === '/transactions/t1') return json(200, mercado)
    if (path === '/transactions/t4') return json(200, uberCancelado)
    if (path.startsWith('/transactions?')) return json(200, pageOf([]))
    return undefined
  }
}

function calls(fetchMock: ReturnType<typeof renderApp>, method: string, url: string) {
  return fetchMock.mock.calls.filter(([input, init]) => String(input) === url && init?.method === method)
}

describe('TransactionFormPage', () => {
  it('cria uma despesa e volta para a lista do mês', async () => {
    const fetchMock = renderApp('/movimentacoes/nova', api((path, init) =>
      path === '/transactions' && init?.method === 'POST' ? json(201, mercado) : undefined))
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Valor'), '230,00')
    await user.selectOptions(screen.getByLabelText('Conta'), 'a1')
    await user.selectOptions(screen.getByLabelText('Categoria'), 'c1')
    await user.type(screen.getByLabelText('Descrição'), ' Mercado ')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByRole('heading', { name: 'Movimentações' })).toBeInTheDocument()
    const [post] = calls(fetchMock, 'POST', '/api/v1/transactions')
    expect(bodyOf(post[1])).toEqual({
      type: 'EXPENSE', accountId: 'a1', destinationAccountId: null, categoryId: 'c1', amount: '230.00',
      date: todayInCampoGrande(), description: 'Mercado', paymentMethod: null, notes: null,
    })
  })

  it('na transferência esconde a categoria e pede destino diferente', async () => {
    const fetchMock = renderApp('/movimentacoes/nova', api())
    const user = userEvent.setup()

    await user.click(await screen.findByRole('radio', { name: 'Transferência' }))
    expect(screen.queryByLabelText('Categoria')).not.toBeInTheDocument()
    await user.type(screen.getByLabelText('Valor'), '10')
    await user.selectOptions(screen.getByLabelText('De'), 'a1')
    await user.selectOptions(screen.getByLabelText('Para'), 'a1')
    await user.type(screen.getByLabelText('Descrição'), 'Saque')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByText('Escolha uma conta diferente da de origem.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST', '/api/v1/transactions')).toHaveLength(0)
  })

  it('?tipo=INCOME pré-seleciona Receita e só oferece categorias ativas de receita', async () => {
    renderApp('/movimentacoes/nova?tipo=INCOME', api())

    expect(await screen.findByRole('radio', { name: 'Receita' })).toBeChecked()
    const category = screen.getByLabelText('Categoria')
    expect(within(category).getByRole('option', { name: 'Salário' })).toBeInTheDocument()
    expect(within(category).queryByRole('option', { name: 'Moradia' })).not.toBeInTheDocument()
    expect(within(screen.getByLabelText('Conta')).queryByRole('option', { name: 'Banco antigo' })).not.toBeInTheDocument()
  })

  it('recusa valor negativo ou zero sem requisição', async () => {
    const fetchMock = renderApp('/movimentacoes/nova', api())
    const user = userEvent.setup()

    const amount = await screen.findByLabelText('Valor')
    for (const value of ['-50', '0,00']) {
      await user.clear(amount)
      await user.type(amount, value)
      await user.click(screen.getByRole('button', { name: 'Salvar' }))
      expect(await screen.findByText('O valor deve ser maior que zero.')).toBeInTheDocument()
    }
    expect(calls(fetchMock, 'POST', '/api/v1/transactions')).toHaveLength(0)
  })

  it('avisa quando a data é anterior ao saldo inicial da conta', async () => {
    renderApp('/movimentacoes/nova', api())
    const user = userEvent.setup()

    await user.selectOptions(await screen.findByLabelText('Conta'), 'a1')
    fireEvent.change(screen.getByLabelText('Data'), { target: { value: '2026-11-30' } })

    expect(await screen.findByText(/Esta data é anterior ao saldo inicial da conta \(01\/12\/2026\)/))
      .toHaveTextContent('A movimentação fica no histórico e não altera o saldo atual.')
  })

  it('edita e envia PUT', async () => {
    const fetchMock = renderApp('/movimentacoes/t1', api((path, init) =>
      path === '/transactions/t1' && init?.method === 'PUT' ? json(200, mercado) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Editar movimentação' })).toBeInTheDocument()
    const description = await screen.findByLabelText('Descrição')
    await waitFor(() => expect(description).toHaveValue('Mercado'))
    await user.clear(description)
    await user.type(description, 'Feira')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    await screen.findByRole('heading', { name: 'Movimentações' })
    const [put] = calls(fetchMock, 'PUT', '/api/v1/transactions/t1')
    expect(bodyOf(put[1])).toMatchObject({
      type: 'EXPENSE', accountId: 'a1', categoryId: 'c1', amount: '230.00', date: '2026-12-04',
      description: 'Feira', paymentMethod: 'PIX',
    })
  })

  it('cancela com motivo obrigatório', async () => {
    const fetchMock = renderApp('/movimentacoes/t1', api((path, init) =>
      path === '/transactions/t1/cancel' && init?.method === 'POST' ? json(200, { ...mercado, status: 'CANCELED' }) : undefined))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Cancelar movimentação' }))
    await user.click(screen.getByRole('button', { name: 'Confirmar cancelamento' }))
    expect(await screen.findByText('Informe o motivo.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST', '/api/v1/transactions/t1/cancel')).toHaveLength(0)

    await user.type(screen.getByLabelText('Motivo do cancelamento'), 'Lançado em dobro')
    await user.click(screen.getByRole('button', { name: 'Confirmar cancelamento' }))

    await screen.findByRole('heading', { name: 'Movimentações' })
    const [cancel] = calls(fetchMock, 'POST', '/api/v1/transactions/t1/cancel')
    expect(bodyOf(cancel[1])).toEqual({ reason: 'Lançado em dobro' })
  })

  it('movimentação cancelada fica só para leitura', async () => {
    renderApp('/movimentacoes/t4', api())

    expect(await screen.findByRole('heading', { name: 'Movimentação cancelada' })).toBeInTheDocument()
    expect(await screen.findByText('Cancelada em 02/12/2026. Motivo: Lançado em dobro')).toBeInTheDocument()
    expect(screen.getByLabelText('Descrição')).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Salvar' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Cancelar movimentação' })).not.toBeInTheDocument()
  })

  it('sem conta ativa mostra o atalho para criar uma', async () => {
    renderApp('/movimentacoes/nova', api(undefined, [bancoAntigo]))

    expect(await screen.findByText('Crie uma conta antes de lançar movimentações.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Criar conta' })).toHaveAttribute('href', '/contas/nova')
  })

  it('clique duplo envia uma vez só', async () => {
    const fetchMock = renderApp('/movimentacoes/nova', api((path, init) =>
      path === '/transactions' && init?.method === 'POST' ? delayed(json(201, mercado)) : undefined))
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Valor'), '230,00')
    await user.selectOptions(screen.getByLabelText('Conta'), 'a1')
    await user.selectOptions(screen.getByLabelText('Categoria'), 'c1')
    await user.type(screen.getByLabelText('Descrição'), 'Mercado')
    await user.dblClick(screen.getByRole('button', { name: 'Salvar' }))

    await screen.findByRole('heading', { name: 'Movimentações' })
    expect(calls(fetchMock, 'POST', '/api/v1/transactions')).toHaveLength(1)
  })
})
