import type { ApiClient } from './apiClient'
import type { Agenda, Dashboard } from './types'

/** Visão geral e agenda (docs/architecture.md §10.7). */
export function createDashboardApi(client: ApiClient) {
  return {
    getDashboard: () => client.request<Dashboard>('/dashboard', { tenant: true }),
    getAgenda: (month?: string) =>
      client.request<Agenda>(month ? `/agenda?month=${month}` : '/agenda', { tenant: true }),
  }
}

export type DashboardApi = ReturnType<typeof createDashboardApi>
