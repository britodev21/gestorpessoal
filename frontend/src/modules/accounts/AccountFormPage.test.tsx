import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { callsTo, delayed, json } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { bancoAntigo, nubank } from './accountFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('AccountFormPage', () => {
  it('creates an account with name and type, then opens its opening balance', async () => {
    const created = { ...nubank, balance: '0.00', openingBalance: null }
    const fetchMock = renderApp('/contas/nova', (path, init) => {
      if (path === '/accounts' && init?.method === 'POST') return json(201, created)
      if (path === '/accounts') return json(200, [created])
      if (path === '/categories') return json(200, [])
      if (path === '/credit-cards') return json(200, [])
      return undefined
    })
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Nome'), 'Nubank')
    await user.selectOptions(screen.getByLabelText('Tipo'), 'Conta bancária')
    expect(screen.queryByLabelText('Saldo inicial')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByRole('heading', { name: 'Saldo inicial' })).toBeInTheDocument()
    expect(await screen.findByLabelText('Conta')).toHaveValue('Nubank')
    const post = fetchMock.mock.calls.find(([input, init]) =>
      String(input) === '/api/v1/accounts' && init?.method === 'POST')
    expect(bodyOf(post?.[1])).toEqual({ name: 'Nubank', type: 'BANK' })
  })

  it('requires a name without calling the API', async () => {
    const fetchMock = renderApp('/contas/nova')
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Salvar' }))

    expect(await screen.findByText('Informe o nome.')).toBeInTheDocument()
    expect(callsTo(fetchMock, '/accounts')).toHaveLength(0)
  })

  it('shows the opening balance with a link to it', async () => {
    renderApp('/contas/a1', (path) => (path === '/accounts/a1' ? json(200, nubank) : undefined))

    const block = await screen.findByRole('region', { name: 'Saldo inicial' })
    expect(block).toHaveTextContent(/R\$\s2\.000,00 em 01\/12\/2026/)
    expect(within(block).getByRole('link', { name: 'Ver saldo inicial' })).toHaveAttribute('href', '/movimentacoes/t0')
  })

  it('offers to inform the opening balance when there is none', async () => {
    const withoutOpening = { ...bancoAntigo, active: true }
    renderApp('/contas/a3', (path) => (path === '/accounts/a3' ? json(200, withoutOpening) : undefined))

    const block = await screen.findByRole('region', { name: 'Saldo inicial' })
    expect(block).toHaveTextContent('Não informado.')
    expect(within(block).getByRole('link', { name: 'Informar saldo inicial' }))
      .toHaveAttribute('href', '/movimentacoes/nova?tipo=OPENING_BALANCE&conta=a3')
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
})
