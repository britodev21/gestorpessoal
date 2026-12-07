import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeApi, json, sessionResponse } from '../test/fakeApi'
import { AuthProvider } from './AuthContext'
import { useAuth } from './useAuth'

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
})
