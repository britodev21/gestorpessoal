import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { FormAlert } from '../../components/FormAlert'
import { toFormError } from '../../components/apiErrors'
import { redirectTo } from '../../services/redirect'
import { ApiError, type SubscriptionView } from '../../services/types'
import { json } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'

vi.mock('../../services/redirect', () => ({ redirectTo: vi.fn() }))

afterEach(() => {
  vi.unstubAllGlobals()
  vi.clearAllMocks()
})

const trial: SubscriptionView = {
  plan: 'PRO', status: 'TRIALING', trialEndsAt: '2026-12-24T15:00:00Z', currentPeriodEnd: null, price: '19.90',
  paymentAvailable: false, owner: true,
}

function plan(view: SubscriptionView, onWrite: (path: string) => Response | undefined = () => undefined) {
  return (path: string, init?: RequestInit) => {
    if (init?.method === 'POST' && path.startsWith('/subscription')) return onWrite(path)
    if (path === '/subscription') return json(200, view)
    return undefined
  }
}

describe('PlanPage (/plano)', () => {
  it('shows the trial, what the Pro includes and that payment is not available yet', async () => {
    renderApp('/plano', plan(trial))

    expect(await screen.findByText('Pro · teste até 24/12/2026')).toBeInTheDocument()
    expect(screen.getByText(/R\$\s19,90 por mês/)).toBeInTheDocument()
    expect(screen.getByText('Importar extratos')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Assinar o Pro' })).toBeDisabled()
    expect(screen.getByText('O pagamento ainda não está disponível.')).toBeInTheDocument()
    expect(screen.getAllByRole('link', { name: 'Plano' })[0]).toHaveAttribute('aria-current', 'page')
  })

  it('sends the owner to the Mercado Pago to subscribe', async () => {
    const user = userEvent.setup()
    renderApp('/plano', plan({ ...trial, plan: 'FREE', status: 'FREE', trialEndsAt: null, paymentAvailable: true },
      (path) => path === '/subscription/checkout' ? json(200, { url: 'https://mp.example/checkout/1' }) : undefined))

    expect(await screen.findByRole('region', { name: 'Plano atual' })).toHaveTextContent('Grátis')
    await user.click(screen.getByRole('button', { name: 'Assinar o Pro' }))

    await waitFor(() => expect(redirectTo).toHaveBeenCalledWith('https://mp.example/checkout/1'))
  })

  it('lets the owner cancel an active subscription', async () => {
    const user = userEvent.setup()
    const active = { ...trial, status: 'ACTIVE' as const, currentPeriodEnd: '2027-02-15', paymentAvailable: true }
    const fetchMock = renderApp('/plano', plan(active, (path) =>
      path === '/subscription/cancel' ? json(200, { ...active, status: 'CANCELED' }) : undefined))

    expect(await screen.findByText('Renova em 15/02/2027')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Assinar o Pro' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Cancelar assinatura' }))
    await user.click(screen.getByRole('button', { name: 'Confirmar cancelamento' }))

    await waitFor(() => expect(fetchMock.mock.calls.some(([url, init]) =>
      String(url).endsWith('/subscription/cancel') && init?.method === 'POST')).toBe(true))
  })

  it('tells the other members to talk to the owner', async () => {
    renderApp('/plano', plan({ ...trial, owner: false, paymentAvailable: true }))

    expect(await screen.findByText('Só o dono do espaço assina ou cancela o plano.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Assinar o Pro' })).not.toBeInTheDocument()
  })
})

describe('Pro feature in the free plan', () => {
  it('the alert links to the plans', () => {
    const error = toFormError(new ApiError(402, 'Recurso do plano Pro', 'Este recurso faz parte do plano Pro.'))

    render(<MemoryRouter><FormAlert {...error} /></MemoryRouter>)

    expect(screen.getByText('Este recurso faz parte do plano Pro.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver planos' })).toHaveAttribute('href', '/plano')
  })
})
