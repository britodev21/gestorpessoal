import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, type Handler } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { moradia } from '../categories/categoryFixtures'
import { cursoCancelado, geladeira, geladeiraDetalhe } from './installmentFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

function api(extra: Handler = () => undefined): Handler {
  return (path, init) => {
    const response = extra(path, init)
    if (response) return response
    if (path === '/categories') return json(200, [moradia])
    if (path === '/installment-plans/p1') return json(200, geladeiraDetalhe)
    if (path === '/installment-plans/p2') return json(200, { ...cursoCancelado, installments: [] })
    if (path === '/installment-plans') return json(200, [geladeira])
    return undefined
  }
}

function calls(fetchMock: ReturnType<typeof renderApp>, method: string, url: string) {
  return fetchMock.mock.calls.filter(([input, init]) => String(input) === url && init?.method === method)
}

describe('InstallmentPlanPage', () => {
  it('mostra as parcelas com o contratado quando o vigente mudou', async () => {
    renderApp('/previstos/parcelamentos/p1', api())

    expect(await screen.findByRole('heading', { name: 'Geladeira' })).toBeInTheDocument()
    expect(await screen.findByText(/R\$\s1\.000,00 em 3x · 1 de 3 quitadas/)).toBeInTheDocument()
    const rows = within(screen.getByRole('list', { name: 'Parcelas' })).getAllByRole('link')
    expect(rows).toHaveLength(3)
    expect(rows[0]).toHaveAttribute('href', '/previstos/e21')
    expect(rows[0]).toHaveTextContent('Pago')
    expect(rows[0]).not.toHaveTextContent('era')
    expect(rows[1]).toHaveTextContent('05/03/2027 (era 28/02/2027)')
    expect(rows[1]).toHaveTextContent(/R\$\s310,00 \(era R\$\s333,33\)/)
    expect(rows[1]).toHaveTextContent('Pendente')
  })

  it('cancela com motivo e volta para a lista', async () => {
    const fetchMock = renderApp('/previstos/parcelamentos/p1', api((path, init) =>
      path === '/installment-plans/p1/cancel' && init?.method === 'POST'
        ? json(200, { ...geladeiraDetalhe, status: 'CANCELED', cancelReason: 'Comprei à vista' }) : undefined))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Cancelar parcelamento' }))
    await user.click(screen.getByRole('button', { name: 'Confirmar cancelamento' }))
    expect(await screen.findByText('Informe o motivo.')).toBeInTheDocument()

    await user.type(screen.getByLabelText('Motivo do cancelamento'), 'Comprei à vista')
    await user.click(screen.getByRole('button', { name: 'Confirmar cancelamento' }))

    expect(await screen.findByRole('list', { name: 'Parcelamentos' })).toBeInTheDocument()
    expect(bodyOf(calls(fetchMock, 'POST', '/api/v1/installment-plans/p1/cancel')[0][1]))
      .toEqual({ reason: 'Comprei à vista' })
  })

  it('cancelado mostra o motivo e não oferece cancelar', async () => {
    renderApp('/previstos/parcelamentos/p2', api())

    expect(await screen.findByText('Cancelado: Desisti do curso')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Cancelar parcelamento' })).not.toBeInTheDocument()
  })
})
