import { vi } from 'vitest'

export type Handler = (path: string, init: RequestInit | undefined) => Response | Promise<Response> | undefined

/** Resposta que só chega depois de {@code ms} milissegundos (requisição em andamento). */
export function delayed(response: Response, ms = 100): Promise<Response> {
  return new Promise((resolve) => setTimeout(() => resolve(response), ms))
}

export function json(status: number, body?: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

export const sessionResponse = {
  accessToken: 'token-1',
  tokenType: 'Bearer',
  expiresIn: 900,
  user: { id: 'u1', name: 'Ana Souza', email: 'ana@x.com' },
}

/**
 * Substitui o fetch global por uma API falsa. Rotas sem handler respondem 404.
 * Por padrão a renovação de sessão falha (usuário anônimo).
 */
export function fakeApi(handler: Handler = () => undefined) {
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const path = String(input).replace(/^\/api\/v1/, '')
    const response = handler(path, init)
    if (response) {
      return response
    }
    if (path === '/auth/refresh') {
      return json(401, { title: 'Sessão expirada' })
    }
    return json(404, { title: 'Não encontrado' })
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

export function callsTo(fetchMock: ReturnType<typeof fakeApi>, path: string) {
  return fetchMock.mock.calls.filter(([input]) => String(input) === `/api/v1${path}`)
}
