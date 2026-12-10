import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { ApiError, type AuthResponse, type TenantMembership, type UserView } from '../services/types'
import { createSessionServices } from './sessionServices'
import { AuthContext, type AuthContextValue, type AuthStatus } from './useAuth'

const TENANT_STORAGE_KEY = 'gp.tenantId'

type RestoreOutcome =
  | { kind: 'session'; session: AuthResponse; memberships: TenantMembership[] }
  | { kind: 'anonymous' }
  | { kind: 'unavailable' }

/** Tenant salvo, se ainda estiver na lista; senão, o primeiro. */
function chooseTenant(tenants: TenantMembership[]): TenantMembership | null {
  const stored = localStorage.getItem(TENANT_STORAGE_KEY)
  return tenants.find((tenant) => tenant.tenantId === stored) ?? tenants[0] ?? null
}

/**
 * Sessão do usuário. O token de acesso fica só em memória; ao abrir o app, a sessão é restaurada
 * pelo cookie de refresh (docs/architecture.md §6.1 e §6.2).
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<AuthStatus>('loading')
  const [user, setUser] = useState<UserView | null>(null)
  const [tenants, setTenants] = useState<TenantMembership[]>([])
  const [activeTenant, setActiveTenant] = useState<TenantMembership | null>(null)

  /** Só o estado React; o token e o tenant da API são limpos por {@code services.clear()}. */
  const clearSession = useCallback(() => {
    setUser(null)
    setTenants([])
    setActiveTenant(null)
    setStatus('anonymous')
  }, [])

  const [services] = useState(() => createSessionServices(clearSession))

  const applyTenant = useCallback((tenant: TenantMembership | null) => {
    services.setTenantId(tenant?.tenantId ?? null)
    setActiveTenant(tenant)
    if (tenant) {
      localStorage.setItem(TENANT_STORAGE_KEY, tenant.tenantId)
    }
  }, [services])

  const openSession = useCallback((session: AuthResponse, memberships: TenantMembership[]) => {
    services.setAccessToken(session.accessToken)
    setUser(session.user)
    setTenants(memberships)
    applyTenant(chooseTenant(memberships))
    setStatus('authenticated')
  }, [services, applyTenant])

  const startSession = useCallback(async (session: AuthResponse) => {
    openSession(session, await services.authApi.getMyTenants(session.accessToken))
  }, [services, openSession])

  /**
   * Restaura a sessão pelo cookie. Só um 401 significa "sem sessão"; sem conexão ou com o servidor
   * fora, o estado fica {@code unavailable} e a tentativa se repete quando a conexão voltar.
   */
  const attemptRestore = useCallback(async (): Promise<RestoreOutcome> => {
    try {
      const session = await services.coordinator.refresh()
      const memberships = await services.authApi.getMyTenants(session.accessToken)
      return { kind: 'session', session, memberships }
    } catch (error) {
      return error instanceof ApiError && error.status === 401 ? { kind: 'anonymous' } : { kind: 'unavailable' }
    }
  }, [services])

  const applyOutcome = useCallback((outcome: RestoreOutcome) => {
    if (outcome.kind === 'session') {
      openSession(outcome.session, outcome.memberships)
    } else if (outcome.kind === 'anonymous') {
      services.clear()
      clearSession()
    } else {
      setStatus('unavailable')
    }
  }, [services, openSession, clearSession])

  const restore = useCallback(() => attemptRestore().then(applyOutcome), [attemptRestore, applyOutcome])

  useEffect(() => {
    let cancelled = false
    attemptRestore().then((outcome) => {
      if (!cancelled) applyOutcome(outcome)
    })
    return () => {
      cancelled = true
    }
  }, [attemptRestore, applyOutcome])

  useEffect(() => {
    if (status !== 'unavailable') return
    const retryWhenOnline = () => {
      void restore()
    }
    window.addEventListener('online', retryWhenOnline)
    return () => window.removeEventListener('online', retryWhenOnline)
  }, [status, restore])

  const value = useMemo<AuthContextValue>(() => ({
    status,
    user,
    tenants,
    activeTenant,
    api: services.api,
    async login(email, password) {
      await startSession(await services.authApi.login(email, password))
    },
    async register(name, email, password) {
      await startSession(await services.authApi.register(name, email, password))
    },
    async logout() {
      // Só limpa a sessão local depois que o servidor revogou a sessão: se falhar, o cookie
      // continuaria valendo atrás de uma tela que diz que o usuário saiu.
      await services.authApi.logout()
      services.clear()
      clearSession()
    },
    retry: () => restore(),
    selectTenant(tenantId) {
      applyTenant(tenants.find((tenant) => tenant.tenantId === tenantId) ?? null)
    },
    async reloadTenants(tenantId) {
      const memberships = await services.authApi.getMyTenants()
      setTenants(memberships)
      applyTenant(memberships.find((tenant) => tenant.tenantId === tenantId) ?? chooseTenant(memberships))
    },
  }), [status, user, tenants, activeTenant, services, startSession, clearSession, applyTenant, restore])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
