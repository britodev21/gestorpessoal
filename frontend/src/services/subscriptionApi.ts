import type { ApiClient } from './apiClient'
import type { SubscriptionView } from './types'

/** O plano do espaço ativo, assinar e cancelar (docs/architecture.md §10.16). */
export function createSubscriptionApi(client: ApiClient) {
  return {
    get: () => client.request<SubscriptionView>('/subscription', { tenant: true }),
    checkout: () => client.request<{ url: string }>('/subscription/checkout', { method: 'POST', tenant: true }),
    cancel: () => client.request<SubscriptionView>('/subscription/cancel', { method: 'POST', tenant: true }),
  }
}
