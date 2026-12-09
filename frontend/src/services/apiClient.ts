import { ApiError } from './types'

export const API_PREFIX = '/api/v1'

export interface ApiClientDeps {
  getAccessToken(): string | null
  getTenantId(): string | null
  /**
   * Renova a sessão e devolve o novo token de acesso. Devolve null quando a sessão acabou (401) e
   * lança exceção em falhas temporárias (sem conexão, servidor indisponível).
   */
  refresh(): Promise<string | null>
  onSessionExpired(): void
  fetchImpl?: typeof fetch
}

export interface RequestOptions extends RequestInit {
  /** Envia o header X-Tenant-Id com o espaço financeiro ativo. */
  tenant?: boolean
  /** Em 401, tenta renovar a sessão e repetir uma vez. Falso nas rotas de autenticação. */
  retryOnUnauthorized?: boolean
  /**
   * Envia o token de acesso. Falso nas rotas de autenticação, cuja credencial é o cookie: um token
   * expirado ali faria o backend recusar o refresh e o logout.
   */
  authenticated?: boolean
}

export interface ApiClient {
  request<T = unknown>(path: string, options?: RequestOptions): Promise<T>
}

export function createApiClient(deps: ApiClientDeps): ApiClient {
  const fetchImpl: typeof fetch = deps.fetchImpl ?? ((input, init) => fetch(input, init))

  function send(path: string, options: RequestOptions, accessToken: string | null, tenantId: string | null): Promise<Response> {
    const { tenant = false, retryOnUnauthorized: _retry, authenticated = true, headers, ...init } = options
    const finalHeaders = new Headers(headers)
    if (authenticated && accessToken) {
      finalHeaders.set('Authorization', `Bearer ${accessToken}`)
    }
    if (tenant && tenantId) {
      finalHeaders.set('X-Tenant-Id', tenantId)
    }
    // No envio de arquivo (FormData) o navegador põe o multipart com a fronteira.
    if (init.body !== undefined && !(init.body instanceof FormData) && !finalHeaders.has('Content-Type')) {
      finalHeaders.set('Content-Type', 'application/json')
    }
    return fetchImpl(API_PREFIX + path, { ...init, headers: finalHeaders, credentials: 'same-origin' })
  }

  return {
    async request<T>(path: string, options: RequestOptions = {}): Promise<T> {
      // O espaço é lido uma vez: a nova tentativa depois de um 401 vai para o mesmo espaço da original,
      // mesmo que a pessoa troque de espaço enquanto a sessão é renovada.
      const tenantId = options.tenant ? deps.getTenantId() : null
      let response = await send(path, options, deps.getAccessToken(), tenantId)

      if (response.status === 401 && (options.retryOnUnauthorized ?? true)) {
        // null = sessão expirada; exceção = falha temporária (rede, 5xx), que não derruba a sessão
        const newToken = await deps.refresh()
        if (!newToken) {
          deps.onSessionExpired()
          throw await toApiError(response)
        }
        response = await send(path, options, newToken, tenantId)
        if (response.status === 401) {
          deps.onSessionExpired()
        }
      }

      if (!response.ok) {
        throw await toApiError(response)
      }
      if (response.status === 204) {
        return undefined as T
      }
      const text = await response.text()
      return (text ? JSON.parse(text) : undefined) as T
    },
  }
}

interface ProblemBody {
  title?: string
  detail?: string
  errors?: Record<string, string>
}

async function toApiError(response: Response): Promise<ApiError> {
  let body: ProblemBody | null = null
  try {
    body = (await response.json()) as ProblemBody
  } catch {
    body = null
  }
  return new ApiError(response.status, body?.title ?? 'Erro inesperado', body?.detail, body?.errors)
}
