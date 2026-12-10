import type { ApiClient, RequestOptions } from './apiClient'
import { deviceTimeZone } from './dates'
import type { AuthResponse, TenantMembership, UserView } from './types'

function post(body?: unknown): RequestOptions {
  return {
    method: 'POST',
    body: body === undefined ? undefined : JSON.stringify(body),
    retryOnUnauthorized: false,
    authenticated: false,
  }
}

export function createAuthApi(client: ApiClient) {
  return {
    register: (name: string, email: string, password: string) =>
      client.request<AuthResponse>('/auth/register', post({ name, email, password, timezone: deviceTimeZone() })),
    login: (email: string, password: string) =>
      client.request<AuthResponse>('/auth/login', post({ email, password })),
    refresh: () => client.request<AuthResponse>('/auth/refresh', post()),
    logout: () => client.request<void>('/auth/logout', post()),
    forgotPassword: (email: string) => client.request<void>('/auth/password/forgot', post({ email })),
    resetPassword: (token: string, newPassword: string) =>
      client.request<void>('/auth/password/reset', post({ token, newPassword })),
    getMe: () => client.request<UserView>('/me'),
    /** {@code accessToken}: usa este token em vez do da sessão (ao abrir a sessão). */
    getMyTenants: (accessToken?: string) => client.request<TenantMembership[]>('/me/tenants',
      accessToken ? { headers: { Authorization: `Bearer ${accessToken}` }, authenticated: false } : {}),
  }
}

export type AuthApi = ReturnType<typeof createAuthApi>
