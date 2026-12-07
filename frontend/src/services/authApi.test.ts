import { describe, expect, it, vi } from 'vitest'
import { createApiClient } from './apiClient'
import { createAuthApi } from './authApi'

function setup() {
  const fetchImpl = vi.fn<typeof fetch>(async () => new Response(null, { status: 204 }))
  const client = createApiClient({
    getAccessToken: () => 'token-expirado',
    getTenantId: () => 'tenant-1',
    refresh: vi.fn(async () => null),
    onSessionExpired: vi.fn(),
    fetchImpl,
  })
  return { authApi: createAuthApi(client), fetchImpl }
}

function authorizationOf(fetchImpl: ReturnType<typeof vi.fn<typeof fetch>>): string | null {
  return new Headers(fetchImpl.mock.calls[0][1]?.headers).get('Authorization')
}

describe('authApi', () => {
  // O token em memória pode estar expirado; nas rotas de autenticação a credencial é o cookie.
  it('does not send the access token when refreshing the session', async () => {
    const { authApi, fetchImpl } = setup()

    await authApi.refresh().catch(() => undefined)

    expect(authorizationOf(fetchImpl)).toBeNull()
  })

  // O espaço criado no cadastro nasce no fuso do aparelho (RN-60), que o sistema acerta pela rede.
  it('sends the device time zone when registering', async () => {
    const { authApi, fetchImpl } = setup()

    await authApi.register('Ana', 'ana@x.com', 'segredo123').catch(() => undefined)

    const body = JSON.parse(String(fetchImpl.mock.calls[0][1]?.body))
    expect(body.timezone).toBeTruthy()
    expect(body.timezone).toBe(Intl.DateTimeFormat().resolvedOptions().timeZone)
  })

  it('does not send the access token when logging out', async () => {
    const { authApi, fetchImpl } = setup()

    await authApi.logout()

    expect(authorizationOf(fetchImpl)).toBeNull()
  })

  it('still sends the access token to protected routes', async () => {
    const { authApi, fetchImpl } = setup()
    fetchImpl.mockResolvedValueOnce(new Response('[]', { status: 200 }))

    await authApi.getMyTenants()

    expect(authorizationOf(fetchImpl)).toBe('Bearer token-expirado')
  })
})
