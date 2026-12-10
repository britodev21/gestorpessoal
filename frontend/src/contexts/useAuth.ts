import { createContext, useContext } from 'react'
import type { ApiClient } from '../services/apiClient'
import type { TenantMembership, UserView } from '../services/types'

/** {@code unavailable}: não deu para conferir a sessão (sem conexão ou servidor fora); não é logout. */
export type AuthStatus = 'loading' | 'authenticated' | 'anonymous' | 'unavailable'

export interface AuthContextValue {
  status: AuthStatus
  user: UserView | null
  tenants: TenantMembership[]
  activeTenant: TenantMembership | null
  login(email: string, password: string): Promise<void>
  register(name: string, email: string, password: string): Promise<void>
  /** Encerra a sessão no servidor. Se falhar, a sessão continua e o erro é lançado. */
  logout(): Promise<void>
  /** Tenta restaurar a sessão de novo (status {@code unavailable}). */
  retry(): Promise<void>
  selectTenant(tenantId: string): void
  /**
   * Busca de novo os espaços (depois de aceitar um convite ou sair de um) e ativa {@code tenantId}, se vier, ou o
   * guardado, ou o primeiro.
   */
  reloadTenants(tenantId?: string): Promise<void>
  api: ApiClient
}

export const AuthContext = createContext<AuthContextValue | null>(null)

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext)
  if (!context) {
    throw new Error('useAuth precisa estar dentro de <AuthProvider>')
  }
  return context
}
