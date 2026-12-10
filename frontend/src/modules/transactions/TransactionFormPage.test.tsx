import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { delayed, json, type Handler } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import type { Account, CreditCard } from '../../services/types'
import { bancoAntigo, carteira, nubank, todayInCampoGrande } from '../accounts/accountFixtures'
import { nubankCard, nubankCardAccount } from '../cards/cardFixtures'
import { antiga, moradia, salario } from '../categories/categoryFixtures'
import { aluguel, luz } from '../schedule/scheduleFixtures'
import {
  compraCartao, mercado, pageOf, pagamentoAluguel, saldoInicialCarteira, saldoInicialNubank, uberCancelado,
} from './transactionFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

/** API falsa com contas, categorias e as movimentações de exemplo; {@code extra} responde o resto. */
function api(extra: Handler = () => undefined, accounts: Account[] = [nubank, carteira, bancoAntigo],
  cards: CreditCard[] = []): Handler {
  return (path, init) => {
    const response = extra(path, init)
    if (response) return response
    if (path === '/accounts') return json(200, accounts)
    if (path === '/credit-cards') return json(200, cards)
    if (path === '/categories') return json(200, [moradia, salario, antiga])
    if (path === '/transactions/t1') return json(200, mercado)
    if (path === '/transactions/t4') return json(200, uberCancelado)
    if (path === '/transactions/t6') return json(200, pagamentoAluguel)
    if (path.startsWith('/transactions?')) return json(200, pageOf([]))
    if (path.startsWith('/scheduled-entries/matches?')) return json(200, [])
    return undefined
  }
}

/** Preenche uma despesa de 1.500,00 na Nubank, o valor do aluguel (scheduleFixtures). */
async function fillRentLikeExpense(user: ReturnType<typeof userEvent.setup>) {
  await user.type(await screen.findByLabelText('Valor'), '1.500,00')
  await user.selectOptions(screen.getByLabelText('Conta'), 'a1')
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

  it('ao criar, a bolinha do + decola', async () => {
    renderApp('/movimentacoes/nova', api((path, init) =>
      path === '/transactions' && init?.method === 'POST' ? json(201, mercado) : undefined))
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Valor'), '230,00')
    await user.selectOptions(screen.getByLabelText('Conta'), 'a1')
    await user.selectOptions(screen.getByLabelText('Categoria'), 'c1')
    await user.type(screen.getByLabelText('Descrição'), 'Mercado')
    expect(screen.queryByTestId('lancamento')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByTestId('lancamento')).toBeInTheDocument()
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
    // Editar não é um lançamento novo: a bolinha do + não decola.
    expect(screen.queryByTestId('lancamento')).not.toBeInTheDocument()
    const [put] = calls(fetchMock, 'PUT', '/api/v1/transactions/t1')
    expect(bodyOf(put[1])).toMatchObject({
      type: 'EXPENSE', accountId: 'a1', categoryId: 'c1', amount: '230.00', date: '2026-12-04',
      description: 'Feira', paymentMethod: 'PIX',
    })
  })

  it('trava valor, data, tipo e conta de uma movimentação importada (RN-59)', async () => {
    renderApp('/movimentacoes/t1', api((path, init) =>
      path === '/transactions/t1' && !init?.method ? json(200, { ...mercado, imported: true }) : undefined))

    const description = await screen.findByLabelText('Descrição')
    await waitFor(() => expect(description).toHaveValue('Mercado'))
    expect(screen.getByText('Veio de um extrato: valor, data, tipo e conta não mudam.')).toBeInTheDocument()
    expect(screen.getByLabelText('Valor')).toBeDisabled()
    expect(screen.getByLabelText('Data')).toBeDisabled()
    expect(screen.getByLabelText('Conta')).toBeDisabled()
    expect(screen.getByRole('radio', { name: 'Receita' })).toBeDisabled()
    expect(description).toBeEnabled()
    expect(screen.getByLabelText('Categoria')).toBeEnabled()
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

  describe('quitação', () => {
    it('só descrição, data, meio e observações mudam, e mostra "Quitação de" com link', async () => {
      const fetchMock = renderApp('/movimentacoes/t6', api((path, init) =>
        path === '/transactions/t6' && init?.method === 'PUT' ? json(200, pagamentoAluguel) : undefined))
      const user = userEvent.setup()

      const description = await screen.findByLabelText('Descrição')
      await waitFor(() => expect(description).toHaveValue('Aluguel de dezembro'))
      expect(screen.getByLabelText('Valor')).toBeDisabled()
      expect(screen.getByLabelText('Conta')).toBeDisabled()
      expect(screen.getByRole('radio', { name: 'Receita' })).toBeDisabled()
      expect(screen.queryByLabelText('Categoria')).not.toBeInTheDocument()
      const paid = screen.getByRole('region', { name: 'Quitação de' })
      expect(within(paid).getByRole('link', { name: /Aluguel/ })).toHaveAttribute('href', '/previstos/e1')

      await user.clear(description)
      await user.type(description, 'Aluguel pago')
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      await screen.findByRole('heading', { name: 'Movimentações' })
      expect(bodyOf(calls(fetchMock, 'PUT', '/api/v1/transactions/t6')[0][1])).toMatchObject({
        type: 'EXPENSE', accountId: 'a1', categoryId: null, amount: '1500.00', description: 'Aluguel pago',
      })
    })

    it('sugere quitar o lançamento parecido e, com "Sim, quitar", envia uma quitação', async () => {
      const fetchMock = renderApp('/movimentacoes/nova', api((path, init) => {
        if (path.startsWith('/scheduled-entries/matches?')) return json(200, [aluguel])
        if (path === '/settlements' && init?.method === 'POST') return json(201, pagamentoAluguel)
        return undefined
      }))
      const user = userEvent.setup()

      await fillRentLikeExpense(user)
      expect(await screen.findByText("É o pagamento de 'Aluguel' (vence 10/12)?")).toBeInTheDocument()
      const matchRequest = fetchMock.mock.calls.map(([input]) => String(input))
        .find((url) => url.startsWith('/api/v1/scheduled-entries/matches?'))
      expect(matchRequest).toContain('direction=OUT&amount=1500.00')
      await user.click(screen.getByRole('button', { name: 'Sim, quitar' }))
      expect(screen.queryByLabelText('Categoria')).not.toBeInTheDocument()
      await user.type(screen.getByLabelText('Descrição'), 'Aluguel')
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      await screen.findByRole('heading', { name: 'Movimentações' })
      expect(calls(fetchMock, 'POST', '/api/v1/transactions')).toHaveLength(0)
      expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/settlements')[0][1])).toEqual({
        accountId: 'a1', date: todayInCampoGrande(), description: 'Aluguel', paymentMethod: null, notes: null,
        allocations: [{ scheduledEntryId: 'e1', amount: '1500.00', interestAmount: null, discountAmount: null }],
      })
    })

    // outra aba quitou ou cancelou o lançamento depois da sugestão: o erro precisa aparecer
    it('mostra os erros da quitação vindos do servidor', async () => {
      renderApp('/movimentacoes/nova', api((path, init) => {
        if (path.startsWith('/scheduled-entries/matches?')) return json(200, [aluguel])
        if (path === '/settlements' && init?.method === 'POST') {
          return json(400, {
            title: 'Dados inválidos', detail: 'Verifique os campos destacados.',
            errors: {
              'allocations[0].scheduledEntryId': 'Este lançamento não está em aberto.',
              'allocations[0].amount': 'O valor passa do que falta quitar.',
            },
          })
        }
        return undefined
      }))
      const user = userEvent.setup()

      await fillRentLikeExpense(user)
      await user.click(await screen.findByRole('button', { name: 'Sim, quitar' }))
      await user.type(screen.getByLabelText('Descrição'), 'Aluguel')
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      expect(await screen.findByText('Este lançamento não está em aberto.')).toBeInTheDocument()
      expect(screen.getByText('O valor passa do que falta quitar.')).toBeInTheDocument()
    })

    it('"Não" segue como despesa comum', async () => {
      const fetchMock = renderApp('/movimentacoes/nova', api((path, init) => {
        if (path.startsWith('/scheduled-entries/matches?')) return json(200, [aluguel])
        if (path === '/transactions' && init?.method === 'POST') return json(201, mercado)
        return undefined
      }))
      const user = userEvent.setup()

      await fillRentLikeExpense(user)
      await screen.findByText("É o pagamento de 'Aluguel' (vence 10/12)?")
      await user.click(screen.getByRole('button', { name: 'Não' }))
      expect(screen.queryByText(/É o pagamento/)).not.toBeInTheDocument()
      await user.selectOptions(screen.getByLabelText('Categoria'), 'c1')
      await user.type(screen.getByLabelText('Descrição'), 'Aluguel')
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      await screen.findByRole('heading', { name: 'Movimentações' })
      expect(calls(fetchMock, 'POST', '/api/v1/transactions')).toHaveLength(1)
      expect(calls(fetchMock, 'POST', '/api/v1/settlements')).toHaveLength(0)
    })

    it('com dois parecidos, a pessoa escolhe qual', async () => {
      const fetchMock = renderApp('/movimentacoes/nova', api((path, init) => {
        if (path.startsWith('/scheduled-entries/matches?')) {
          return json(200, [aluguel, { ...luz, amount: '1500.00', remainingAmount: '1500.00' }])
        }
        if (path === '/settlements' && init?.method === 'POST') return json(201, pagamentoAluguel)
        return undefined
      }))
      const user = userEvent.setup()

      await fillRentLikeExpense(user)
      expect(await screen.findByText('É o pagamento de um destes?')).toBeInTheDocument()
      await user.click(screen.getByRole('button', { name: 'Luz (vence 01/12)' }))
      await user.type(screen.getByLabelText('Descrição'), 'Luz')
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      await screen.findByRole('heading', { name: 'Movimentações' })
      expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/settlements')[0][1])).toMatchObject({
        allocations: [{ scheduledEntryId: 'e2', amount: '1500.00' }],
      })
    })
  })

  describe('saldo inicial', () => {
    const withoutOpening = { ...bancoAntigo, active: true }
    const accounts = [nubank, carteira, withoutOpening]
    const newOpening = '/movimentacoes/nova?tipo=OPENING_BALANCE&conta=a3'

    it('cria o saldo inicial negativo e volta para as contas', async () => {
      const fetchMock = renderApp(newOpening, api((path, init) => path === '/transactions' && init?.method === 'POST'
        ? json(201, { ...saldoInicialNubank, accountId: 'a3', amount: '-150.50' }) : undefined, accounts))
      const user = userEvent.setup()

      expect(await screen.findByRole('heading', { name: 'Saldo inicial' })).toBeInTheDocument()
      expect(await screen.findByLabelText('Conta')).toHaveValue('Banco antigo')
      expect(within(screen.getByRole('main')).queryByRole('radio')).not.toBeInTheDocument()
      expect(screen.queryByLabelText('Categoria')).not.toBeInTheDocument()
      expect(screen.queryByLabelText('Meio de pagamento')).not.toBeInTheDocument()
      await user.type(screen.getByLabelText('Valor'), '150,50')
      await user.click(screen.getByRole('checkbox', { name: 'Saldo negativo' }))
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      expect(await screen.findByRole('heading', { name: 'Contas' })).toBeInTheDocument()
      const [post] = calls(fetchMock, 'POST', '/api/v1/transactions')
      expect(bodyOf(post[1])).toEqual({
        type: 'OPENING_BALANCE', accountId: 'a3', destinationAccountId: null, categoryId: null, amount: '-150.50',
        date: todayInCampoGrande(), description: 'Saldo inicial', paymentMethod: null, notes: null,
      })
    })

    it('aceita saldo inicial zero', async () => {
      const fetchMock = renderApp(newOpening, api((path, init) => path === '/transactions' && init?.method === 'POST'
        ? json(201, { ...saldoInicialNubank, accountId: 'a3', amount: '0.00' }) : undefined, accounts))
      const user = userEvent.setup()

      await user.type(await screen.findByLabelText('Valor'), '0,00')
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      await screen.findByRole('heading', { name: 'Contas' })
      expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/transactions')[0][1])).toMatchObject({ amount: '0.00' })
    })

    // a conta foi arquivada em outra aba: o erro vem no campo accountId e precisa aparecer
    it('mostra o erro da conta vindo do servidor', async () => {
      renderApp(newOpening, api((path, init) => path === '/transactions' && init?.method === 'POST'
        ? json(400, {
          title: 'Dados inválidos', detail: 'Verifique os campos destacados.',
          errors: { accountId: 'Esta conta está arquivada.' },
        })
        : undefined, accounts))
      const user = userEvent.setup()

      await user.type(await screen.findByLabelText('Valor'), '10,00')
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      expect(await screen.findByText('Esta conta está arquivada.')).toBeInTheDocument()
    })

    it('conta que já tem saldo inicial mostra o link para ele', async () => {
      renderApp('/movimentacoes/nova?tipo=OPENING_BALANCE&conta=a1', api())

      expect(await screen.findByText('Esta conta já tem saldo inicial.')).toBeInTheDocument()
      expect(screen.getByRole('link', { name: 'Ver saldo inicial' })).toHaveAttribute('href', '/movimentacoes/t0')
      expect(screen.queryByLabelText('Valor')).not.toBeInTheDocument()
    })

    it('conta arquivada ou inexistente não recebe saldo inicial', async () => {
      renderApp('/movimentacoes/nova?tipo=OPENING_BALANCE&conta=a3', api())

      expect(await screen.findByText('Conta não encontrada ou arquivada.')).toBeInTheDocument()
      expect(screen.getByRole('link', { name: 'Voltar para contas' })).toHaveAttribute('href', '/contas')
    })

    it('edita o saldo inicial e volta para a lista do mês', async () => {
      const fetchMock = renderApp('/movimentacoes/t0', api((path, init) => {
        if (path === '/transactions/t0' && init?.method === 'PUT') return json(200, { ...saldoInicialNubank, amount: '2500.00' })
        if (path === '/transactions/t0') return json(200, saldoInicialNubank)
        return undefined
      }))
      const user = userEvent.setup()

      const amount = await screen.findByLabelText('Valor')
      expect(screen.getByRole('heading', { name: 'Saldo inicial' })).toBeInTheDocument()
      expect(amount).toHaveValue('2.000,00')
      expect(screen.getByLabelText('Saldo em')).toHaveValue('2026-12-01')
      expect(screen.getByRole('checkbox', { name: 'Saldo negativo' })).not.toBeChecked()
      await user.clear(amount)
      await user.type(amount, '2.500,00')
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      expect(await screen.findByText('Nenhuma movimentação neste mês.')).toBeInTheDocument()
      const [put] = calls(fetchMock, 'PUT', '/api/v1/transactions/t0')
      expect(bodyOf(put[1])).toMatchObject({
        type: 'OPENING_BALANCE', accountId: 'a1', amount: '2500.00', date: '2026-12-01',
      })
    })

    it('mostra o saldo negativo como valor com "Saldo negativo" marcado', async () => {
      renderApp('/movimentacoes/t5', api((path) =>
        path === '/transactions/t5' ? json(200, saldoInicialCarteira) : undefined))

      expect(await screen.findByLabelText('Valor')).toHaveValue('150,50')
      expect(screen.getByRole('checkbox', { name: 'Saldo negativo' })).toBeChecked()
    })

    it('"Agora não" volta para as contas', async () => {
      renderApp(newOpening, api(undefined, accounts))
      const user = userEvent.setup()

      await user.click(await screen.findByRole('link', { name: 'Agora não' }))

      expect(await screen.findByRole('heading', { name: 'Contas' })).toBeInTheDocument()
    })

    it('a data do saldo é hoje no fuso do espaço, não no do navegador', async () => {
      vi.useFakeTimers({ toFake: ['Date'] })
      vi.setSystemTime(new Date('2026-12-07T20:00:00Z')) // em Tóquio (UTC+9) já é 08/12
      try {
        renderApp(newOpening, api((path) => (path === '/me/tenants'
          ? json(200, [{ tenantId: 't1', name: 'Finanças de Ana', role: 'OWNER', timezone: 'Asia/Tokyo' }])
          : undefined), accounts))

        const date = await screen.findByLabelText('Saldo em')
        expect(date).toHaveValue('2026-12-08')
        expect(date).toHaveAttribute('max', '2026-12-08')
      } finally {
        vi.useRealTimers()
      }
    })
  })

  describe('credit card purchase', () => {
    const withCard = (extra?: Handler) => api(extra, [nubank, carteira, nubankCardAccount], [nubankCard])

    beforeEach(() => {
      // 15/01/2027 em Campo Grande: a compra de hoje cai na fatura de fevereiro (fecha 03/02, vence 10/02)
      vi.useFakeTimers({ toFake: ['Date'] })
      vi.setSystemTime(new Date('2027-01-15T15:00:00Z'))
    })

    afterEach(() => {
      vi.useRealTimers()
    })

    it('shows installments and the invoice hint, without payment method', async () => {
      renderApp('/movimentacoes/nova', withCard())
      const user = userEvent.setup()

      await user.selectOptions(await screen.findByLabelText('Conta'), 'c1')
      expect(screen.getByRole('option', { name: 'Nubank (cartão)' })).toBeInTheDocument()
      expect(screen.queryByLabelText('Meio de pagamento')).not.toBeInTheDocument()
      expect(screen.getByText('Cai na fatura de fevereiro (vence 10/02)')).toBeInTheDocument()

      await user.type(screen.getByLabelText('Valor'), '1.200,00')
      const installments = screen.getByLabelText('Parcelas')
      await user.clear(installments)
      await user.type(installments, '10')
      expect(screen.getByText('Cai nas faturas de fevereiro a novembro: 10x de R$ 120,00')).toBeInTheDocument()

      await user.clear(installments)
      await user.type(installments, '7')
      expect(screen.getByText(/R\$\s171,48 na 1ª e 6x de R\$\s171,42/)).toBeInTheDocument()
    })

    it('starts with the card chosen when coming from "Nova compra"', async () => {
      renderApp('/movimentacoes/nova?tipo=EXPENSE&conta=c1', withCard())

      expect(await screen.findByLabelText('Conta')).toHaveValue('c1')
      expect(screen.getByLabelText('Parcelas')).toHaveValue('1')
    })

    it('warns when the purchase passes the available limit (decisão 74)', async () => {
      renderApp('/movimentacoes/nova', withCard())
      const user = userEvent.setup()

      await user.selectOptions(await screen.findByLabelText('Conta'), 'c1')
      await user.type(screen.getByLabelText('Valor'), '6.000,00')

      expect(screen.getByText(/Passa do disponível no cartão \(R\$\s5\.000,00\)\. A compra é registrada mesmo assim\./))
        .toBeInTheDocument()
    })

    it('sends the installments and no payment method', async () => {
      const fetchMock = renderApp('/movimentacoes/nova', withCard((path, init) =>
        path === '/transactions' && init?.method === 'POST' ? json(201, compraCartao) : undefined))
      const user = userEvent.setup()

      await user.type(await screen.findByLabelText('Valor'), '300')
      await user.selectOptions(screen.getByLabelText('Conta'), 'c1')
      await user.selectOptions(screen.getByLabelText('Categoria'), 'c1')
      await user.type(screen.getByLabelText('Descrição'), 'Geladeira')
      await user.clear(screen.getByLabelText('Parcelas'))
      await user.type(screen.getByLabelText('Parcelas'), '3')
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      await waitFor(() => expect(calls(fetchMock, 'POST', '/api/v1/transactions')).toHaveLength(1))
      expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/transactions')[0][1])).toMatchObject({
        type: 'EXPENSE', accountId: 'c1', amount: '300.00', installmentCount: 3, paymentMethod: null,
      })
    })

    it('keeps cards out of income and transfers (decisão 79)', async () => {
      renderApp('/movimentacoes/nova', withCard())
      const user = userEvent.setup()

      expect(within(await screen.findByLabelText('Conta')).getByRole('option', { name: 'Nubank (cartão)' }))
        .toBeInTheDocument()
      await user.click(screen.getByLabelText('Receita'))
      expect(within(screen.getByLabelText('Conta')).queryByRole('option', { name: /cartão/ })).not.toBeInTheDocument()
      await user.click(screen.getByLabelText('Transferência'))
      expect(within(screen.getByLabelText('De')).queryByRole('option', { name: /cartão/ })).not.toBeInTheDocument()
      expect(within(screen.getByLabelText('Para')).queryByRole('option', { name: /cartão/ })).not.toBeInTheDocument()
    })

    it('offers to refund a card purchase and shows what was refunded', async () => {
      renderApp('/movimentacoes/t9', withCard((path) =>
        path === '/transactions/t9' ? json(200, { ...compraCartao, refundedAmount: '20.00' }) : undefined))

      expect(await screen.findByRole('link', { name: 'Estornar' })).toHaveAttribute('href', '/movimentacoes/t9/estornar')
      expect(screen.getByText(/Já estornado: R\$\s20,00/)).toBeInTheDocument()
    })

    it('the money of a loan only changes its description and notes and is not canceled here', async () => {
      const money = { ...compraCartao, id: 'd1', type: 'LOAN_DISBURSEMENT' as const, accountId: 'a1', categoryId: null,
        amount: '10000.00', description: 'Empréstimo recebido: Carro', paymentMethod: null, installmentCount: null,
        creditCardId: null, invoices: [] }
      renderApp('/movimentacoes/d1', withCard((path) => (path === '/transactions/d1' ? json(200, money) : undefined)))

      expect(await screen.findByText(/Dinheiro de um empréstimo: só a descrição e as observações mudam/))
        .toBeInTheDocument()
      expect(screen.getByLabelText('Valor')).toBeDisabled()
      expect(screen.queryByLabelText('Categoria')).not.toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Cancelar movimentação' })).not.toBeInTheDocument()
    })

    it('a refund only changes its description and notes', async () => {
      const refund = { ...compraCartao, id: 'r1', type: 'REFUND' as const, amount: '20.00', description: 'Estorno: Geladeira',
        installmentCount: null, invoices: [], refundedTransactionId: 't9', refundedAmount: null }
      renderApp('/movimentacoes/r1', withCard((path) => (path === '/transactions/r1' ? json(200, refund) : undefined)))

      expect(await screen.findByText('Estorno de uma compra no cartão: só a descrição e as observações mudam.'))
        .toBeInTheDocument()
      expect(screen.getByRole('link', { name: 'Ver a compra' })).toHaveAttribute('href', '/movimentacoes/t9')
      expect(screen.getByLabelText('Valor')).toBeDisabled()
      expect(screen.getByLabelText('Data')).toBeDisabled()
      expect(screen.getByLabelText('Categoria')).toBeDisabled()
      expect(screen.getByLabelText('Descrição')).toBeEnabled()
      expect(screen.queryByRole('group', { name: 'Tipo' })).not.toBeInTheDocument()
      expect(screen.queryByLabelText('Meio de pagamento')).not.toBeInTheDocument()
    })

    it('locks amount, date, account and installments when editing a purchase (decisão 76)', async () => {
      const fetchMock = renderApp('/movimentacoes/t9', withCard((path, init) => {
        if (path === '/transactions/t9' && init?.method === 'PUT') return json(200, compraCartao)
        if (path === '/transactions/t9') return json(200, compraCartao)
        return undefined
      }))
      const user = userEvent.setup()

      expect(await screen.findByText('Valor, data, conta e parcelas não mudam. Para corrigir, cancele e lance de novo.'))
        .toBeInTheDocument()
      expect(screen.getByLabelText('Valor')).toBeDisabled()
      expect(screen.getByLabelText('Data')).toBeDisabled()
      expect(screen.getByLabelText('Conta')).toBeDisabled()
      expect(screen.getByLabelText('Parcelas')).toBeDisabled()
      expect(screen.getByLabelText('Parcelas')).toHaveValue('3')
      expect(screen.getByRole('link', { name: 'março/2027' })).toHaveAttribute('href', '/cartoes/k1/faturas/2027-03')

      await user.clear(screen.getByLabelText('Descrição'))
      await user.type(screen.getByLabelText('Descrição'), 'Geladeira nova')
      await user.click(screen.getByRole('button', { name: 'Salvar' }))

      await waitFor(() => expect(calls(fetchMock, 'PUT', '/api/v1/transactions/t9')).toHaveLength(1))
      expect(bodyOf(calls(fetchMock, 'PUT', '/api/v1/transactions/t9')[0][1])).toMatchObject({
        description: 'Geladeira nova', installmentCount: 3, paymentMethod: null, amount: '300.00',
      })
    })
  })
})
