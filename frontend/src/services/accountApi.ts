import type { ApiClient } from './apiClient'
import type { Account, AccountInput } from './types'

export function createAccountApi(client: ApiClient) {
  const json = (body: unknown) => JSON.stringify(body)
  return {
    listAccounts: () => client.request<Account[]>('/accounts', { tenant: true }),
    getAccount: (id: string) => client.request<Account>(`/accounts/${id}`, { tenant: true }),
    createAccount: (input: AccountInput) =>
      client.request<Account>('/accounts', { method: 'POST', body: json(input), tenant: true }),
    updateAccount: (id: string, input: AccountInput) =>
      client.request<Account>(`/accounts/${id}`, { method: 'PUT', body: json(input), tenant: true }),
    archiveAccount: (id: string) => client.request<Account>(`/accounts/${id}/archive`, { method: 'POST', tenant: true }),
    reactivateAccount: (id: string) =>
      client.request<Account>(`/accounts/${id}/reactivate`, { method: 'POST', tenant: true }),
    deleteAccount: (id: string) => client.request<void>(`/accounts/${id}`, { method: 'DELETE', tenant: true }),
  }
}

export type AccountApi = ReturnType<typeof createAccountApi>
