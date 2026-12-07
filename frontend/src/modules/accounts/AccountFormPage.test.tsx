import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { callsTo, delayed, json } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { bancoAntigo, carteira, todayInCampoGrande, nubank } from './accountFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('AccountFormPage', () => {
  it('creates an account from a Brazilian-formatted value', async () => {
    const fetchMock = renderApp('/contas/nova', (path, init) => {
      if (path === '/accounts' && init?.method === 'POST') return json(201, nubank)
      if (path === '/accounts') return json(200, [nubank])
      return undefined
    })
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Nome'), 'Nubank')
    await user.selectOptions(screen.getByLabelText('Tipo'), 'Conta bancária')
    await user.clear(screen.getByLabelText('Saldo inicial'))
    await user.type(screen.getByLabelText('Saldo inicial'), '1.234,56')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByRole('heading', { name: 'Contas' })).toBeInTheDocument()
    const post = fetchMock.mock.calls.find(([input, init]) =>
      String(input) === '/api/v1/accounts' && init?.method === 'POST')
    expect(bodyOf(post?.[1])).toEqual({
      name: 'Nubank', type: 'BANK', initialBalance: '1234.56', initialBalanceDate: todayInCampoGrande(),
    })
  })

  it('shows a field error for an invalid value without calling the API', async () => {
    const fetchMock = renderApp('/contas/nova')
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Nome'), 'Nubank')
    await user.clear(screen.getByLabelText('Saldo inicial'))
    await user.type(screen.getByLabelText('Saldo inicial'), '1,2,3')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByText('Valor inválido. Use o formato 1.234,56.')).toBeInTheDocument()
    expect(callsTo(fetchMock, '/accounts')).toHaveLength(0)
  })

  it("shows the server's name error under the field", async () => {
    renderApp('/contas/nova', (path, init) => {
      if (path === '/accounts' && init?.method === 'POST') {
        return json(409, {
          title: 'Nome já usado', detail: 'Já existe uma conta com esse nome.',
          errors: { name: 'Já existe uma conta com esse nome.' },
        })
      }
      return undefined
    })
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Nome'), 'Nubank')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByText('Já existe uma conta com esse nome.')).toBeInTheDocument()
    expect(screen.getByLabelText('Nome')).toHaveAttribute('aria-invalid', 'true')
  })

  it('archived account is read-only until reactivated', async () => {
    renderApp('/contas/a3', (path, init) => {
      if (path === '/accounts/a3/reactivate' && init?.method === 'POST') return json(200, { ...bancoAntigo, active: true })
      if (path === '/accounts/a3') return json(200, bancoAntigo)
      return undefined
    })
    const user = userEvent.setup()

    expect(await screen.findByText('Conta arquivada. Reative para editar.')).toBeInTheDocument()
    expect(screen.getByLabelText('Nome')).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Salvar' })).toBeDisabled()

    await user.click(screen.getByRole('button', { name: 'Reativar' }))

    expect(await screen.findByLabelText('Nome')).toBeEnabled()
    expect(screen.queryByText('Conta arquivada. Reative para editar.')).not.toBeInTheDocument()
  })

  it('links to the account transactions when editing', async () => {
    renderApp('/contas/a1', (path) => (path === '/accounts/a1' ? json(200, nubank) : undefined))

    expect(await screen.findByRole('link', { name: 'Ver movimentações' }))
      .toHaveAttribute('href', '/movimentacoes?conta=a1')
  })

  it('deletes after confirmation', async () => {
    const fetchMock = renderApp('/contas/a1', (path, init) => {
      if (path === '/accounts/a1' && init?.method === 'DELETE') return new Response(null, { status: 204 })
      if (path === '/accounts/a1') return json(200, nubank)
      if (path === '/accounts') return json(200, [])
      return undefined
    })
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Excluir' }))
    expect(screen.getByText('Excluir a conta Nubank? Essa ação não pode ser desfeita.')).toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === 'DELETE')).toBe(false)

    await user.click(screen.getByRole('button', { name: 'Excluir definitivamente' }))

    expect(await screen.findByRole('heading', { name: 'Contas' })).toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([input, init]) =>
      String(input) === '/api/v1/accounts/a1' && init?.method === 'DELETE')).toBe(true)
  })

  it('shows why archiving failed', async () => {
    renderApp('/contas/a1', (path, init) => {
      if (path === '/accounts/a1/archive' && init?.method === 'POST') {
        return json(409, { title: 'Saldo diferente de zero', detail: 'Só é possível arquivar uma conta com saldo zero.' })
      }
      if (path === '/accounts/a1') return json(200, nubank)
      return undefined
    })
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Arquivar' }))
    expect(screen.getByText('Arquivar a conta Nubank?')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Confirmar arquivamento' }))

    expect(await screen.findByText('Saldo diferente de zero')).toBeInTheDocument()
    expect(screen.getByText('Só é possível arquivar uma conta com saldo zero.')).toBeInTheDocument()
  })

  it('disables changes while offline', async () => {
    vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(false)
    renderApp('/contas/a1', (path) => (path === '/accounts/a1' ? json(200, nubank) : undefined))

    expect(await screen.findByRole('button', { name: 'Salvar' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Arquivar' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Excluir' })).toBeDisabled()
  })

  it('sends a single reactivation on double click', async () => {
    const fetchMock = renderApp('/contas/a3', (path, init) => {
      if (path === '/accounts/a3/reactivate' && init?.method === 'POST') return delayed(json(200, { ...bancoAntigo, active: true }))
      if (path === '/accounts/a3') return json(200, bancoAntigo)
      return undefined
    })
    const user = userEvent.setup()

    await user.dblClick(await screen.findByRole('button', { name: 'Reativar' }))

    await waitFor(() => expect(screen.getByLabelText('Nome')).toBeEnabled())
    expect(callsTo(fetchMock, '/accounts/a3/reactivate')).toHaveLength(1)
  })

  it('creates a negative balance with the "Saldo negativo" option (no minus key on phone keypads)', async () => {
    const fetchMock = renderApp('/contas/nova', (path, init) => {
      if (path === '/accounts' && init?.method === 'POST') return json(201, carteira)
      if (path === '/accounts') return json(200, [carteira])
      return undefined
    })
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Nome'), 'Cheque especial')
    await user.clear(screen.getByLabelText('Saldo inicial'))
    await user.type(screen.getByLabelText('Saldo inicial'), '150,50')
    await user.click(screen.getByRole('checkbox', { name: 'Saldo negativo' }))
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    await screen.findByRole('heading', { name: 'Contas' })
    const post = fetchMock.mock.calls.find(([input, init]) =>
      String(input) === '/api/v1/accounts' && init?.method === 'POST')
    expect(bodyOf(post?.[1])).toMatchObject({ initialBalance: '-150.50' })
  })

  it('shows a negative balance as an amount with "Saldo negativo" checked', async () => {
    renderApp('/contas/a2', (path) => (path === '/accounts/a2' ? json(200, carteira) : undefined))

    expect(await screen.findByLabelText('Saldo inicial')).toHaveValue('150,50')
    expect(screen.getByRole('checkbox', { name: 'Saldo negativo' })).toBeChecked()
  })

  it("defaults the balance date to today in the space's timezone, not the browser's", async () => {
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date('2026-12-07T20:00:00Z')) // em Tóquio (UTC+9) já é 08/12
    try {
      renderApp('/contas/nova', (path) => (path === '/me/tenants'
        ? json(200, [{ tenantId: 't1', name: 'Finanças de Ana', role: 'OWNER', timezone: 'Asia/Tokyo' }])
        : undefined))

      const date = await screen.findByLabelText('Saldo em')
      expect(date).toHaveValue('2026-12-08')
      expect(date).toHaveAttribute('max', '2026-12-08')
    } finally {
      vi.useRealTimers()
    }
  })
})
