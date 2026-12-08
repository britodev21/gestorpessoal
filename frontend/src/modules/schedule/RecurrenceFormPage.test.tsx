import { fireEvent, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, type Handler } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { carteira, nubank } from '../accounts/accountFixtures'
import { moradia, salario } from '../categories/categoryFixtures'
import { academiaEncerrada, internetJaneiro, internetMensal, salarioMensal } from './recurrenceFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

/** API falsa com contas, categorias e as regras de exemplo; {@code extra} responde o resto. */
function api(extra: Handler = () => undefined): Handler {
  return (path, init) => {
    const response = extra(path, init)
    if (response) return response
    if (path === '/accounts') return json(200, [nubank, carteira])
    if (path === '/categories') return json(200, [moradia, salario])
    if (path === '/recurrences/r1') return json(200, { ...internetMensal, entries: [internetJaneiro] })
    if (path === '/recurrences/r3') return json(200, { ...academiaEncerrada, entries: [] })
    if (path === '/recurrences') return json(200, [internetMensal])
    return undefined
  }
}

function calls(fetchMock: ReturnType<typeof renderApp>, method: string, url: string) {
  return fetchMock.mock.calls.filter(([input, init]) => String(input) === url && init?.method === method)
}

describe('RecurrenceFormPage', () => {
  it('cria uma recorrência a receber com a prévia das datas', async () => {
    const fetchMock = renderApp('/previstos/recorrencias/nova?direcao=IN', api((path, init) =>
      path === '/recurrences' && init?.method === 'POST' ? json(201, salarioMensal) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Nova recorrência' })).toBeInTheDocument()
    expect(await screen.findByRole('radio', { name: 'A receber' })).toBeChecked()
    await user.type(screen.getByLabelText('Descrição'), 'Salário')
    await user.type(screen.getByLabelText('Valor'), '5.000,00')
    await user.selectOptions(screen.getByLabelText('Categoria'), 'c2')
    expect(screen.getByLabelText('Frequência')).toHaveValue('MONTHLY')
    fireEvent.change(screen.getByLabelText('Início'), { target: { value: '2030-01-05' } })

    const preview = screen.getByRole('region', { name: 'Prévia da agenda' })
    expect(preview).toHaveTextContent('Todo mês, dia 5')
    expect(preview).toHaveTextContent('Próximas: 05/01/2030, 05/02/2030, 05/03/2030')

    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByRole('list', { name: 'Recorrências' })).toBeInTheDocument()
    expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/recurrences')[0][1])).toEqual({
      direction: 'IN', description: 'Salário', amount: '5000.00', categoryId: 'c2', accountId: null,
      frequency: 'MONTHLY', intervalCount: 1, startDate: '2030-01-05', endDate: null,
    })
  })

  it('a cada 2 semanas muda a frase e as datas', async () => {
    renderApp('/previstos/recorrencias/nova', api())
    const user = userEvent.setup()

    await user.selectOptions(await screen.findByLabelText('Frequência'), 'WEEKLY')
    const interval = screen.getByLabelText(/A cada/)
    await user.clear(interval)
    await user.type(interval, '2')
    fireEvent.change(screen.getByLabelText('Início'), { target: { value: '2030-01-01' } })

    const preview = screen.getByRole('region', { name: 'Prévia da agenda' })
    expect(preview).toHaveTextContent('A cada 2 semanas, às terças')
    expect(preview).toHaveTextContent('Próximas: 01/01/2030, 15/01/2030, 29/01/2030')
  })

  it('avisa quando o início está no passado', async () => {
    renderApp('/previstos/recorrencias/nova', api())

    fireEvent.change(await screen.findByLabelText('Início'), { target: { value: '2020-01-05' } })

    expect(screen.getByText(/As datas antes de hoje não são geradas/)).toBeInTheDocument()
  })

  it('valida antes de enviar', async () => {
    const fetchMock = renderApp('/previstos/recorrencias/nova', api())
    const user = userEvent.setup()

    const interval = await screen.findByLabelText(/A cada/)
    await user.clear(interval)
    await user.type(interval, '0')
    fireEvent.change(screen.getByLabelText('Início'), { target: { value: '2030-01-05' } })
    fireEvent.change(screen.getByLabelText('Fim (opcional)'), { target: { value: '2030-01-04' } })
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(screen.getByText('Informe a descrição.')).toBeInTheDocument()
    expect(screen.getByText('Informe o valor.')).toBeInTheDocument()
    expect(screen.getByText('Escolha a categoria.')).toBeInTheDocument()
    expect(screen.getByText('Use um intervalo de 1 a 99.')).toBeInTheDocument()
    expect(screen.getByText('O fim não pode ser antes do início.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST', '/api/v1/recurrences')).toHaveLength(0)
  })

  it('mostra o erro de campo do servidor', async () => {
    renderApp('/previstos/recorrencias/nova', api((path, init) =>
      path === '/recurrences' && init?.method === 'POST'
        ? json(400, { title: 'Dados inválidos', errors: { endDate: 'O fim não pode estar no passado.' } })
        : undefined))
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Descrição'), 'Internet')
    await user.type(screen.getByLabelText('Valor'), '120')
    await user.selectOptions(screen.getByLabelText('Categoria'), 'c1')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByText('O fim não pode estar no passado.')).toBeInTheDocument()
  })

  it('edita com a agenda só para leitura, as opções e os lançamentos gerados', async () => {
    const fetchMock = renderApp('/previstos/recorrencias/r1', api((path, init) =>
      path === '/recurrences/r1' && init?.method === 'PUT' ? json(200, internetMensal) : undefined))
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Editar recorrência' })).toBeInTheDocument()
    expect(await screen.findByLabelText('Descrição')).toHaveValue('Internet')
    expect(screen.queryByLabelText('Frequência')).not.toBeInTheDocument()
    expect(screen.getByText(/Todo mês, dia 5/)).toBeInTheDocument()
    const generated = screen.getByRole('list', { name: 'Lançamentos gerados' })
    expect(within(generated).getByRole('link', { name: /05\/01\/2027/ })).toHaveAttribute('href', '/previstos/e10')
    expect(screen.queryByLabelText('Cancelar os lançamentos pendentes depois do novo fim')).not.toBeInTheDocument()

    const amount = screen.getByLabelText('Valor')
    await user.clear(amount)
    await user.type(amount, '150')
    await user.click(screen.getByLabelText('Aplicar também aos lançamentos pendentes a partir de hoje'))
    fireEvent.change(screen.getByLabelText('Fim (opcional)'), { target: { value: '2027-01-20' } })
    await user.click(screen.getByLabelText('Cancelar os lançamentos pendentes depois do novo fim'))
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    await screen.findByRole('list', { name: 'Recorrências' })
    expect(bodyOf(calls(fetchMock, 'PUT', '/api/v1/recurrences/r1')[0][1])).toEqual({
      direction: 'OUT', description: 'Internet', amount: '150.00', categoryId: 'c1', accountId: 'a1',
      frequency: 'MONTHLY', intervalCount: 1, startDate: '2026-12-05', endDate: '2027-01-20',
      applyToPending: true, cancelPendingAfterEnd: true,
    })
  })

  it('encerra com a opção de cancelar os pendentes', async () => {
    const fetchMock = renderApp('/previstos/recorrencias/r1', api((path, init) =>
      path === '/recurrences/r1/end' && init?.method === 'POST'
        ? json(200, { ...internetMensal, active: false, nextOccurrence: null }) : undefined))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Encerrar recorrência' }))
    await user.click(screen.getByLabelText('Cancelar os lançamentos pendentes a partir de hoje'))
    await user.click(screen.getByRole('button', { name: 'Confirmar encerramento' }))

    await screen.findByRole('list', { name: 'Recorrências' })
    expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/recurrences/r1/end')[0][1])).toEqual({ cancelPending: true })
  })

  it('encerrada abre só para leitura', async () => {
    renderApp('/previstos/recorrencias/r3', api())

    expect(await screen.findByRole('heading', { name: 'Recorrência encerrada' })).toBeInTheDocument()
    expect(screen.getByLabelText('Descrição')).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Salvar' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Encerrar recorrência' })).not.toBeInTheDocument()
  })
})
