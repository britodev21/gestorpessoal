import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import type { AuthResponse, TenantMembership, UserView } from '../services/types'
import { createSessionServices } from './sessionServices'
import { AuthContext, type AuthContextValue, type AuthStatus } from './useAuth'

const TENANT_STORAGE_KEY = 'gp.tenantId'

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

  const startSession = useCallback(async (session: AuthResponse) => {
    services.setAccessToken(session.accessToken)
    const memberships = await services.authApi.getMyTenants()
    setUser(session.user)
    setTenants(memberships)
    applyTenant(chooseTenant(memberships))
    setStatus('authenticated')
  }, [services, applyTenant])

  useEffect(() => {
    let cancelled = false
    services.coordinator.refresh()
      .then(async (session) => {
        if (!cancelled) {
          await startSession(session)
        }
      })
      .catch(() => {
        if (!cancelled) {
          services.clear()
          clearSession()
        }
      })
    return () => {
      cancelled = true
    }
  }, [services, startSession, clearSession])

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
      try {
        await services.authApi.logout()
      } finally {
        services.clear()
        clearSession()
      }
    },
    selectTenant(tenantId) {
      applyTenant(tenants.find((tenant) => tenant.tenantId === tenantId) ?? null)
    },
  }), [status, user, tenants, activeTenant, services, startSession, clearSession, applyTenant])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
