import type { ApiClient } from './apiClient'
import type { Summary, SummaryPeriod } from './types'

/** O Resumo por dia, semana ou mês (docs/architecture.md §10.21); sem {@code date}, o período de hoje. */
export function createSummaryApi(client: ApiClient) {
  return {
    getSummary: (period: SummaryPeriod, date?: string) => {
      const params = new URLSearchParams({ period })
      if (date) params.set('date', date)
      return client.request<Summary>(`/summary?${params.toString()}`, { tenant: true })
    },
  }
}

export type SummaryApi = ReturnType<typeof createSummaryApi>
