import { createContext, useContext } from 'react'
import type { ApiClient } from '../services/apiClient'
import type { TenantMembership, UserView } from '../services/types'

export type AuthStatus = 'loading' | 'authenticated' | 'anonymous'

export interface AuthContextValue {
  status: AuthStatus
  user: UserView | null
  tenants: TenantMembership[]
  activeTenant: TenantMembership | null
  login(email: string, password: string): Promise<void>
  register(name: string, email: string, password: string): Promise<void>
  logout(): Promise<void>
  selectTenant(tenantId: string): void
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
