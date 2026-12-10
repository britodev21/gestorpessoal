import { createApiClient, type ApiClient } from '../services/apiClient'
import { createAuthApi, type AuthApi } from '../services/authApi'
import { createRefreshCoordinator, type RefreshCoordinator } from '../services/refreshCoordinator'
import { ApiError } from '../services/types'

export interface SessionServices {
  api: ApiClient
  authApi: AuthApi
  coordinator: RefreshCoordinator
  setAccessToken(token: string | null): void
  setTenantId(tenantId: string | null): void
  /** Esquece token e tenant (logout ou sessão expirada). */
  clear(): void
}

/**
 * Cliente de API ligado à sessão. O token de acesso fica só aqui, em memória; o tenant ativo vai
 * no header X-Tenant-Id. Em 401, a sessão é renovada uma única vez (docs/architecture.md §6.1).
 */
export function createSessionServices(onSessionExpired: () => void): SessionServices {
  let accessToken: string | null = null
  let tenantId: string | null = null
  let coordinator: RefreshCoordinator | null = null

  function clear() {
    accessToken = null
    tenantId = null
  }

  const api = createApiClient({
    getAccessToken: () => accessToken,
    getTenantId: () => tenantId,
    refresh: async () => {
      try {
        const renewed = await coordinator!.refresh()
        accessToken = renewed.accessToken
        return accessToken
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) {
          return null
        }
        throw error
      }
    },
    onSessionExpired: () => {
      clear()
      onSessionExpired()
    },
  })
  const authApi = createAuthApi(api)
  coordinator = createRefreshCoordinator(() => authApi.refresh())

  return {
    api,
    authApi,
    coordinator,
    setAccessToken: (token) => { accessToken = token },
    setTenantId: (id) => { tenantId = id },
    clear,
  }
}
