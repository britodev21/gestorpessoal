import type { ApiClient } from './apiClient'
import type { NotificationInbox, NotificationPreferences, SpendingLimit } from './types'

/** Avisos, preferências e limites de gasto do espaço ativo (docs/architecture.md §10.15). */
export function createNotificationApi(client: ApiClient) {
  const send = <T>(path: string, method: string, body?: unknown) =>
    client.request<T>(path, { method, tenant: true, ...(body === undefined ? {} : { body: JSON.stringify(body) }) })
  return {
    inbox: () => client.request<NotificationInbox>('/notifications', { tenant: true }),
    unreadCount: () => client.request<{ count: number }>('/notifications/unread-count', { tenant: true }),
    read: (id: string) => send<void>(`/notifications/${id}/read`, 'POST'),
    readAll: () => send<void>('/notifications/read-all', 'POST'),
    preferences: () => client.request<NotificationPreferences>('/notifications/preferences', { tenant: true }),
    savePreferences: (input: NotificationPreferences) =>
      send<NotificationPreferences>('/notifications/preferences', 'PUT', input),
    limits: () => client.request<SpendingLimit[]>('/spending-limits', { tenant: true }),
    addLimit: (categoryId: string | null, amount: string) =>
      send<SpendingLimit>('/spending-limits', 'POST', { categoryId, amount }),
    removeLimit: (id: string) => send<void>(`/spending-limits/${id}`, 'DELETE'),
  }
}

export type NotificationApi = ReturnType<typeof createNotificationApi>
