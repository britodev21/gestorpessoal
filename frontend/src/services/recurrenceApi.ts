import type { ApiClient } from './apiClient'
import type { Recurrence, RecurrenceInput } from './types'

/** Recorrências: regras que geram os lançamentos previstos (architecture.md §10.5). */
export function createRecurrenceApi(client: ApiClient) {
  const json = (body: unknown) => JSON.stringify(body)
  return {
    list: () => client.request<Recurrence[]>('/recurrences', { tenant: true }),
    get: (id: string) => client.request<Recurrence>(`/recurrences/${id}`, { tenant: true }),
    create: (input: RecurrenceInput) =>
      client.request<Recurrence>('/recurrences', { method: 'POST', body: json(input), tenant: true }),
    update: (id: string, input: RecurrenceInput) =>
      client.request<Recurrence>(`/recurrences/${id}`, { method: 'PUT', body: json(input), tenant: true }),
    /** Encerra a partir de hoje; {@code cancelPending} cancela os pendentes de hoje em diante (RN-26). */
    end: (id: string, cancelPending: boolean) =>
      client.request<Recurrence>(`/recurrences/${id}/end`,
        { method: 'POST', body: json({ cancelPending }), tenant: true }),
  }
}

export type RecurrenceApi = ReturnType<typeof createRecurrenceApi>
