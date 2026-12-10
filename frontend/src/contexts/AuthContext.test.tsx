import { act, render, screen, waitFor } from '@testing-library/react'
import { useEffect } from 'react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeApi, json, sessionResponse } from '../test/fakeApi'
import { AuthProvider } from './AuthContext'
import { useAuth, type AuthContextValue } from './useAuth'

const tenants = [
  { tenantId: 't1', name: 'Finanças de Ana', role: 'OWNER' },
  { tenantId: 't2', name: 'Família Souza', role: 'OWNER' },
]

function Probe() {
  const { status, user, activeTenant } = useAuth()
  return (
    <div>
      <span data-testid="status">{status}</span>
      <span data-testid="user">{user?.name ?? ''}</span>
      <span data-testid="tenant">{activeTenant?.name ?? ''}</span>
    </div>
  )
}

const captured: { current: AuthContextValue | null } = { current: null }

function Capture() {
  const auth = useAuth()
  useEffect(() => {
    captured.current = auth
  })
  return null
}

function loggedInApi() {
  return fakeApi((path) => {
    if (path === '/auth/refresh') return json(200, sessionResponse)
    if (path === '/me/tenants') return json(200, tenants)
    return undefined
  })
}

afterEach(() => {
  vi.unstubAllGlobals()
  localStorage.clear()
})

describe('AuthContext', () => {
  it('restores the session on mount via refresh and loads tenants', async () => {
    loggedInApi()

    render(<AuthProvider><Probe /></AuthProvider>)

    expect(await screen.findByText('authenticated')).toBeInTheDocument()
    expect(screen.getByTestId('user')).toHaveTextContent('Ana Souza')
    expect(screen.getByTestId('tenant')).toHaveTextContent('Finanças de Ana')
  })

  it('becomes anonymous when refresh fails', async () => {
    fakeApi()

    render(<AuthProvider><Probe /></AuthProvider>)

    expect(await screen.findByText('anonymous', {}, { timeout: 3000 })).toBeInTheDocument()
  })

  it('keeps the stored tenant when it is still in the list', async () => {
    localStorage.setItem('gp.tenantId', 't2')
    loggedInApi()

    render(<AuthProvider><Probe /></AuthProvider>)

    expect(await screen.findByText('Família Souza')).toBeInTheDocument()
  })

  it('picks the first tenant when the stored one is no longer available', async () => {
    localStorage.setItem('gp.tenantId', 'removido')
    loggedInApi()

    render(<AuthProvider><Probe /></AuthProvider>)

    expect(await screen.findByText('Finanças de Ana')).toBeInTheDocument()
    expect(localStorage.getItem('gp.tenantId')).toBe('t1')
  })

  it('waits instead of logging out when the network is down, and recovers when it comes back', async () => {
    let networkUp = false
    fakeApi((path) => {
      if (!networkUp) throw new TypeError('Failed to fetch')
      if (path === '/auth/refresh') return json(200, sessionResponse)
      if (path === '/me/tenants') return json(200, tenants)
      return undefined
    })

    render(<AuthProvider><Probe /></AuthProvider>)
    expect(await screen.findByText('unavailable')).toBeInTheDocument()

    networkUp = true
    // O listener de 'online' é registrado num efeito que roda depois da renderização; sob carga, o
    // primeiro evento pode sair antes dele. Repetir o evento até a sessão voltar evita essa corrida.
    await waitFor(() => {
      window.dispatchEvent(new Event('online'))
      expect(screen.getByText('authenticated')).toBeInTheDocument()
    })
  })

  it('keeps the session when logout fails', async () => {
    let logoutFails = true
    fakeApi((path) => {
      if (path === '/auth/refresh') return json(200, sessionResponse)
      if (path === '/me/tenants') return json(200, tenants)
      if (path === '/auth/logout' && logoutFails) throw new TypeError('Failed to fetch')
      return undefined
    })
    render(<AuthProvider><Probe /><Capture /></AuthProvider>)
    expect(await screen.findByText('authenticated')).toBeInTheDocument()

    await act(async () => {
      await expect(captured.current!.logout()).rejects.toBeInstanceOf(TypeError)
    })

    expect(screen.getByTestId('status')).toHaveTextContent('authenticated')
    logoutFails = false
  })
})
