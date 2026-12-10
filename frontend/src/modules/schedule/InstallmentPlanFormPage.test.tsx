import { fireEvent, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, type Handler } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { carteira, nubank } from '../accounts/accountFixtures'
import { moradia, salario } from '../categories/categoryFixtures'
import { geladeira, geladeiraDetalhe } from './installmentFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

function api(extra: Handler = () => undefined): Handler {
  return (path, init) => {
    const response = extra(path, init)
    if (response) return response
    if (path === '/accounts') return json(200, [nubank, carteira])
    if (path === '/categories') return json(200, [moradia, salario])
    if (path === '/installment-plans/p1') return json(200, geladeiraDetalhe)
    return undefined
  }
}

function calls(fetchMock: ReturnType<typeof renderApp>, method: string, url: string) {
  return fetchMock.mock.calls.filter(([input, init]) => String(input) === url && init?.method === method)
}

async function fill(user: ReturnType<typeof userEvent.setup>, amount: string, count: string) {
  await user.type(await screen.findByLabelText('Descrição'), 'Geladeira')
  await user.type(screen.getByLabelText('Valor'), amount)
  await user.type(screen.getByLabelText('Parcelas'), count)
  fireEvent.change(screen.getByLabelText('Primeiro vencimento'), { target: { value: '2027-01-31' } })
  await user.selectOptions(screen.getByLabelText('Categoria'), 'c1')
}

describe('InstallmentPlanFormPage', () => {
  it('cria pelo valor total, com os centavos na 1ª parcela, e abre o parcelamento', async () => {
    const fetchMock = renderApp('/previstos/parcelamentos/novo', api((path, init) =>
      path === '/installment-plans' && init?.method === 'POST' ? json(201, geladeira) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Novo parcelamento' })).toBeInTheDocument()
    await fill(user, '1.000,00', '3')
    expect(screen.getByRole('radio', { name: 'Valor total' })).toBeChecked()

    const preview = screen.getByRole('region', { name: 'Prévia das parcelas' })
    const rows = within(preview).getAllByRole('listitem')
    expect(rows).toHaveLength(3)
    expect(rows[0]).toHaveTextContent(/1.*31\/01\/2027.*R\$\s333,34/)
    expect(rows[1]).toHaveTextContent(/2.*28\/02\/2027.*R\$\s333,33/)
    expect(rows[2]).toHaveTextContent(/3.*31\/03\/2027.*R\$\s333,33/)
    expect(preview).toHaveTextContent(/Total R\$\s1\.000,00/)

    await user.click(screen.getByRole('button', { name: 'Criar parcelamento' }))

    expect(await screen.findByRole('heading', { name: 'Geladeira' })).toBeInTheDocument()
    expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/installment-plans')[0][1])).toEqual({
      description: 'Geladeira', totalAmount: '1000.00', installmentAmount: null, installmentCount: 3,
      firstDueDate: '2027-01-31', categoryId: 'c1', accountId: null,
    })
  })

  it('pelo valor da parcela, o total é parcela × N', async () => {
    const fetchMock = renderApp('/previstos/parcelamentos/novo', api((path, init) =>
      path === '/installment-plans' && init?.method === 'POST' ? json(201, geladeira) : undefined))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('radio', { name: 'Valor da parcela' }))
    await fill(user, '150', '4')

    expect(screen.getByRole('region', { name: 'Prévia das parcelas' })).toHaveTextContent(/Total R\$\s600,00/)
    await user.click(screen.getByRole('button', { name: 'Criar parcelamento' }))

    await screen.findByRole('heading', { name: 'Geladeira' })
    expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/installment-plans')[0][1])).toMatchObject({
      totalAmount: null, installmentAmount: '150.00', installmentCount: 4,
    })
  })

  it('acima de 12 parcelas, resume o resto', async () => {
    renderApp('/previstos/parcelamentos/novo', api())
    const user = userEvent.setup()

    await fill(user, '2.400,00', '24')

    const preview = screen.getByRole('region', { name: 'Prévia das parcelas' })
    expect(within(preview).getAllByRole('listitem')).toHaveLength(12)
    expect(preview).toHaveTextContent('e mais 12 parcelas até 31/12/2028')
  })

  it('valida antes de enviar', async () => {
    const fetchMock = renderApp('/previstos/parcelamentos/novo', api())
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Criar parcelamento' }))

    expect(screen.getByText('Informe a descrição.')).toBeInTheDocument()
    expect(screen.getByText('Informe o valor.')).toBeInTheDocument()
    expect(screen.getByText('Informe o número de parcelas.')).toBeInTheDocument()
    expect(screen.getByText('Informe o primeiro vencimento.')).toBeInTheDocument()
    expect(screen.getByText('Escolha a categoria.')).toBeInTheDocument()

    await fill(user, '0,02', '3')
    await user.click(screen.getByRole('button', { name: 'Criar parcelamento' }))
    expect(screen.getByText('Cada parcela ficaria abaixo de R$ 0,01.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST', '/api/v1/installment-plans')).toHaveLength(0)
  })

  it('mostra o erro de campo do servidor', async () => {
    renderApp('/previstos/parcelamentos/novo', api((path, init) =>
      path === '/installment-plans' && init?.method === 'POST'
        ? json(400, { title: 'Dados inválidos', errors: { categoryId: 'Esta categoria está arquivada.' } })
        : undefined))
    const user = userEvent.setup()

    await fill(user, '1.000,00', '3')
    await user.click(screen.getByRole('button', { name: 'Criar parcelamento' }))

    expect(await screen.findByText('Esta categoria está arquivada.')).toBeInTheDocument()
  })
})
