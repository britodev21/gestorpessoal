import { describe, expect, it, vi } from 'vitest'
import { createApiClient, type ApiClientDeps } from './apiClient'
import { ApiError } from './types'

function jsonResponse(status: number, body?: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': status >= 400 ? 'application/problem+json' : 'application/json' },
  })
}

function setup(overrides: Partial<ApiClientDeps> = {}) {
  let token: string | null = 'token-1'
  const fetchImpl = vi.fn<typeof fetch>()
  const deps: ApiClientDeps = {
    getAccessToken: () => token,
    getTenantId: () => 'tenant-1',
    refresh: vi.fn(async () => {
      token = 'token-2'
      return 'token-2'
    }),
    onSessionExpired: vi.fn(),
    fetchImpl,
    ...overrides,
  }
  return { client: createApiClient(deps), deps, fetchImpl }
}

function headersOf(fetchImpl: ReturnType<typeof vi.fn<typeof fetch>>, call: number): Headers {
  return new Headers(fetchImpl.mock.calls[call][1]?.headers)
}

describe('apiClient', () => {
  it('sends bearer token and tenant header when tenant is true', async () => {
    const { client, fetchImpl } = setup()
    fetchImpl.mockResolvedValue(jsonResponse(200, [{ id: '1' }]))

    const result = await client.request<{ id: string }[]>('/categories', { tenant: true })

    expect(fetchImpl.mock.calls[0][0]).toBe('/api/v1/categories')
    expect(headersOf(fetchImpl, 0).get('Authorization')).toBe('Bearer token-1')
    expect(headersOf(fetchImpl, 0).get('X-Tenant-Id')).toBe('tenant-1')
    expect(result).toEqual([{ id: '1' }])
  })

  it('lets the browser set the multipart content type of a file upload', async () => {
    const { client, fetchImpl } = setup()
    fetchImpl.mockResolvedValue(jsonResponse(201, { id: 'b1' }))
    const form = new FormData()
    form.append('accountId', 'a1')

    await client.request('/imports', { method: 'POST', body: form, tenant: true })

    expect(headersOf(fetchImpl, 0).has('Content-Type')).toBe(false)
    expect(fetchImpl.mock.calls[0][1]?.body).toBe(form)
  })

  it('does not send tenant header when tenant is false', async () => {
    const { client, fetchImpl } = setup()
    fetchImpl.mockResolvedValue(jsonResponse(200, {}))

    await client.request('/me')

    expect(headersOf(fetchImpl, 0).has('X-Tenant-Id')).toBe(false)
  })

  it('refreshes once on 401 and retries the request with the new token', async () => {
    const { client, deps, fetchImpl } = setup()
    fetchImpl.mockResolvedValueOnce(jsonResponse(401, { title: 'Unauthorized' }))
    fetchImpl.mockResolvedValueOnce(jsonResponse(200, { ok: true }))

    const result = await client.request('/me')

    expect(deps.refresh).toHaveBeenCalledTimes(1)
    expect(headersOf(fetchImpl, 1).get('Authorization')).toBe('Bearer token-2')
    expect(result).toEqual({ ok: true })
  })

  it('calls onSessionExpired and throws ApiError when refresh fails', async () => {
    const { client, deps, fetchImpl } = setup({ refresh: vi.fn(async () => null) })
    fetchImpl.mockResolvedValue(jsonResponse(401, { title: 'Unauthorized' }))

    await expect(client.request('/me')).rejects.toMatchObject({ status: 401 })
    expect(deps.onSessionExpired).toHaveBeenCalledTimes(1)
  })

  it('keeps the session when refresh fails for a temporary reason', async () => {
    const { client, deps, fetchImpl } = setup({ refresh: vi.fn(async () => { throw new TypeError('Failed to fetch') }) })
    fetchImpl.mockResolvedValue(jsonResponse(401, { title: 'Unauthorized' }))

    await expect(client.request('/me')).rejects.toBeInstanceOf(TypeError)
    expect(deps.onSessionExpired).not.toHaveBeenCalled()
  })

  it('does not refresh when retryOnUnauthorized is false', async () => {
    const { client, deps, fetchImpl } = setup()
    fetchImpl.mockResolvedValue(jsonResponse(401, { title: 'E-mail ou senha inválidos' }))

    await expect(client.request('/auth/login', { method: 'POST', retryOnUnauthorized: false }))
      .rejects.toMatchObject({ status: 401, title: 'E-mail ou senha inválidos' })
    expect(deps.refresh).not.toHaveBeenCalled()
    expect(deps.onSessionExpired).not.toHaveBeenCalled()
  })

  it('parses problem details into ApiError with title, detail and errors', async () => {
    const { client, fetchImpl } = setup()
    fetchImpl.mockResolvedValue(jsonResponse(400, {
      title: 'Dados inválidos',
      detail: 'Verifique os campos destacados.',
      errors: { email: 'E-mail inválido.' },
    }))

    const error = await client.request('/auth/register', { method: 'POST' }).catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({
      status: 400,
      title: 'Dados inválidos',
      detail: 'Verifique os campos destacados.',
      errors: { email: 'E-mail inválido.' },
    })
  })

  it('returns undefined for 204 responses', async () => {
    const { client, fetchImpl } = setup()
    fetchImpl.mockResolvedValue(new Response(null, { status: 204 }))

    await expect(client.request('/auth/logout', { method: 'POST' })).resolves.toBeUndefined()
  })
  it('keeps the original tenant when retrying after 401', async () => {
    let tenant = 'tenant-1'
    const { client, fetchImpl } = setup({
      getTenantId: () => tenant,
      refresh: vi.fn(async () => {
        tenant = 'tenant-2'
        return 'token-2'
      }),
    })
    fetchImpl.mockResolvedValueOnce(jsonResponse(401, { title: 'Unauthorized' }))
    fetchImpl.mockResolvedValueOnce(jsonResponse(201, { id: 'a1' }))

    await client.request('/accounts', { method: 'POST', body: '{}', tenant: true })

    expect(headersOf(fetchImpl, 0).get('X-Tenant-Id')).toBe('tenant-1')
    expect(headersOf(fetchImpl, 1).get('X-Tenant-Id')).toBe('tenant-1')
  })
})
