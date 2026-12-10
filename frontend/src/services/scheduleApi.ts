import type { ApiClient } from './apiClient'
import type {
  EntryDirection, EntryFilters, EntryInput, EntryPage, ScheduledEntry, SettlementInput, Transaction,
} from './types'

/** Query string da lista, sempre na mesma ordem. */
function queryOf(filters: EntryFilters): string {
  const params = new URLSearchParams()
  params.set('direction', filters.direction)
  params.set('situation', filters.situation ?? 'OPEN')
  if (filters.to) params.set('to', filters.to)
  if (filters.page !== undefined) params.set('page', String(filters.page))
  if (filters.size !== undefined) params.set('size', String(filters.size))
  return params.toString()
}

/** Lançamentos previstos (a pagar e a receber) e quitações (architecture.md §10.4). */
export function createScheduleApi(client: ApiClient) {
  const json = (body: unknown) => JSON.stringify(body)
  return {
    listEntries: (filters: EntryFilters) =>
      client.request<EntryPage>(`/scheduled-entries?${queryOf(filters)}`, { tenant: true }),
    getEntry: (id: string) => client.request<ScheduledEntry>(`/scheduled-entries/${id}`, { tenant: true }),
    createEntry: (input: EntryInput) =>
      client.request<ScheduledEntry>('/scheduled-entries', { method: 'POST', body: json(input), tenant: true }),
    updateEntry: (id: string, input: EntryInput) =>
      client.request<ScheduledEntry>(`/scheduled-entries/${id}`, { method: 'PUT', body: json(input), tenant: true }),
    cancelEntry: (id: string, reason: string) =>
      client.request<ScheduledEntry>(`/scheduled-entries/${id}/cancel`,
        { method: 'POST', body: json({ reason }), tenant: true }),
    /** Sugestão da RN-19: em aberto, com o mesmo restante e vencimento até 7 dias da data. */
    matches: (direction: EntryDirection, amount: string, date: string) =>
      client.request<ScheduledEntry[]>(
        `/scheduled-entries/matches?${new URLSearchParams({ direction, amount, date }).toString()}`, { tenant: true }),
    settle: (input: SettlementInput) =>
      client.request<Transaction>('/settlements', { method: 'POST', body: json(input), tenant: true }),
  }
}

export type ScheduleApi = ReturnType<typeof createScheduleApi>
