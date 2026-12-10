import { act, render, screen, waitForElementToBeRemoved, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider } from '../contexts/AuthContext'
import { fakeApi, json, sessionResponse } from '../test/fakeApi'
import { nubankCard } from '../modules/cards/cardFixtures'
import { renderApp } from '../test/renderApp'
import { announceLaunch } from '../services/launch'
import { markUpdateReady, resetPwaState, startInstallWatch } from '../services/pwa'
import { IPHONE, fakeWindow } from '../test/pwaFakes'
import { AppLayout } from './AppLayout'

function renderLoggedIn(logout: () => Response) {
  fakeApi((path) => {
    if (path === '/auth/refresh') return json(200, sessionResponse)
    if (path === '/me/tenants') return json(200, [{ tenantId: 't1', name: 'Finanças de Ana', role: 'OWNER' }])
    if (path === '/auth/logout') return logout()
    return undefined
  })
  render(
    <MemoryRouter initialEntries={['/']}>
      <AuthProvider>
        <Routes>
          <Route element={<AppLayout />}>
            <Route index element={<p>conteúdo</p>} />
          </Route>
          <Route path="/entrar" element={<p>tela de login</p>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  )
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  resetPwaState()
})

describe('AppLayout', () => {
  it('shows an error and keeps the user in when logout fails', async () => {
    renderLoggedIn(() => {
      throw new TypeError('Failed to fetch')
    })
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Sair' }))

    expect(await screen.findByText(/Não foi possível sair/)).toBeInTheDocument()
    expect(screen.getByText('conteúdo')).toBeInTheDocument()
  })

  it('goes to the login page after a successful logout', async () => {
    renderLoggedIn(() => new Response(null, { status: 204 }))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Sair' }))

    expect(await screen.findByText('tela de login')).toBeInTheDocument()
  })

  it('disables logout while offline', async () => {
    vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(false)

    renderLoggedIn(() => new Response(null, { status: 204 }))

    expect(await screen.findByRole('button', { name: 'Sair' })).toBeDisabled()
  })
  it('has links to accounts and categories', async () => {
    renderLoggedIn(() => new Response(null, { status: 204 }))

    expect(await screen.findByRole('link', { name: 'Contas' })).toHaveAttribute('href', '/contas')
    expect(screen.getByRole('link', { name: 'Categorias' })).toHaveAttribute('href', '/categorias')
    expect(screen.getByRole('link', { name: 'Movimentações' })).toHaveAttribute('href', '/movimentacoes')
    expect(screen.getByRole('link', { name: 'Resumo' })).toHaveAttribute('href', '/resumo')
  })

  it('offers a button to record a new transaction', async () => {
    renderLoggedIn(() => new Response(null, { status: 204 }))

    expect(await screen.findByRole('link', { name: 'Lançar movimentação' }))
      .toHaveAttribute('href', '/movimentacoes/nova?tipo=EXPENSE')
    expect(screen.getByRole('link', { name: 'Visão geral' })).toHaveAttribute('aria-current', 'page')
  })

  it('opens "Mais" with Categorias, Tema and Sair, and Esc gives the focus back', async () => {
    renderLoggedIn(() => new Response(null, { status: 204 }))
    const user = userEvent.setup()

    const more = await screen.findByRole('button', { name: 'Mais' })
    expect(more).toHaveAttribute('aria-expanded', 'false')
    await user.click(more)

    const menu = screen.getByRole('dialog', { name: 'Mais' })
    expect(more).toHaveAttribute('aria-expanded', 'true')
    expect(within(menu).getByRole('link', { name: 'Categorias' })).toHaveFocus()
    expect(within(menu).getByRole('link', { name: 'Resumo' })).toHaveAttribute('href', '/resumo')
    expect(within(menu).getByRole('radiogroup', { name: 'Tema' })).toBeInTheDocument()
    expect(within(menu).getByRole('button', { name: 'Sair' })).toBeInTheDocument()
    await user.keyboard('{Escape}')

    expect(screen.queryByRole('dialog', { name: 'Mais' })).not.toBeInTheDocument()
    expect(more).toHaveFocus()
  })

  it('offers to install the app in "Mais" and in the sidebar when the browser allows it', async () => {
    startInstallWatch(fakeWindow(IPHONE))
    renderLoggedIn(() => new Response(null, { status: 204 }))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Mais' }))

    expect(within(screen.getByRole('dialog', { name: 'Mais' })).getByRole('button', { name: 'Instalar app' }))
      .toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: 'Instalar app' })).toHaveLength(2)
  })

  it('shows the new version notice', async () => {
    markUpdateReady(async () => undefined)
    renderLoggedIn(() => new Response(null, { status: 204 }))

    expect(await screen.findByText('Versão nova do app disponível.')).toBeInTheDocument()
  })

  it('logs out from "Mais" too', async () => {
    renderLoggedIn(() => new Response(null, { status: 204 }))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Mais' }))
    await user.click(within(screen.getByRole('dialog', { name: 'Mais' })).getByRole('button', { name: 'Sair' }))

    expect(await screen.findByText('tela de login')).toBeInTheDocument()
  })

  it('launches the + ball when a new entry is saved and clears it afterwards', async () => {
    renderLoggedIn(() => new Response(null, { status: 204 }))
    await screen.findByRole('link', { name: 'Lançar movimentação' })
    expect(screen.queryByTestId('lancamento')).not.toBeInTheDocument()

    act(() => announceLaunch())

    const ball = screen.getByTestId('lancamento')
    expect(ball).toHaveAttribute('aria-hidden', 'true')
    await waitForElementToBeRemoved(ball, { timeout: 3000 })
  })

  it('skips the launch when the system asks for less motion', async () => {
    vi.stubGlobal('matchMedia', (query: string) => ({
      matches: query.includes('reduce'), media: query, addEventListener: () => undefined,
      removeEventListener: () => undefined, addListener: () => undefined, removeListener: () => undefined,
    }))
    renderLoggedIn(() => new Response(null, { status: 204 }))
    await screen.findByRole('link', { name: 'Lançar movimentação' })

    act(() => announceLaunch())

    expect(screen.queryByTestId('lancamento')).not.toBeInTheDocument()
  })

  it('keeps Contas marked on the card pages', async () => {
    renderApp('/cartoes/k1/editar', (path) => (path === '/credit-cards/k1' ? json(200, nubankCard) : undefined))

    expect(await screen.findByRole('link', { name: 'Contas' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('link', { name: 'Categorias' })).not.toHaveAttribute('aria-current')
  })
})
