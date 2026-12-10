import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { compraCartao } from './transactionFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const purchase = { ...compraCartao, refundedAmount: '20.00' }

describe('RefundPage (/movimentacoes/:id/estornar)', () => {
  it('suggests what is left to refund and goes back to the purchase', async () => {
    const fetchMock = renderApp('/movimentacoes/t9/estornar', (path, init) => {
      if (path === '/transactions/t9/refunds' && init?.method === 'POST') {
        return json(201, { ...purchase, id: 'r1', type: 'REFUND', refundedTransactionId: 't9' })
      }
      if (path === '/transactions/t9') return json(200, purchase)
      return undefined
    })
    const user = userEvent.setup()

    expect(await screen.findByRole('heading', { name: 'Estornar compra' })).toBeInTheDocument()
    expect(await screen.findByText(/Geladeira · R\$\s300,00/)).toBeInTheDocument()
    expect(screen.getByText(/Já estornado: R\$\s20,00/)).toBeInTheDocument()
    expect(screen.getByLabelText('Valor')).toHaveValue('280,00')
    expect(screen.getByLabelText('Descrição (opcional)')).toHaveAttribute('placeholder', 'Estorno: Geladeira')
    await user.clear(screen.getByLabelText('Valor'))
    await user.type(screen.getByLabelText('Valor'), '50,00')
    await user.click(screen.getByRole('button', { name: 'Estornar' }))

    const post = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/refunds'))
    expect(bodyOf(post?.[1])).toEqual({ amount: '50.00', date: expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/),
      description: null })
  })

  it('shows the server errors on the fields', async () => {
    renderApp('/movimentacoes/t9/estornar', (path, init) => {
      if (path === '/transactions/t9/refunds' && init?.method === 'POST') {
        return json(400, { title: 'Dados inválidos', detail: 'Verifique os campos destacados.',
          errors: { amount: 'O estorno passa do valor da compra que falta estornar (R$ 280,00).' } })
      }
      if (path === '/transactions/t9') return json(200, purchase)
      return undefined
    })
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Estornar' }))

    expect(await screen.findByText(/O estorno passa do valor da compra/)).toBeInTheDocument()
  })
})
