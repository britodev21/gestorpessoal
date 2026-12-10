import type { ApiClient } from './apiClient'
import type { Loan, LoanInput, LoanPreview } from './types'

/** Empréstimos e financiamentos (docs/architecture.md §10.13). */
export function createLoanApi(client: ApiClient) {
  const json = (body: unknown) => JSON.stringify(body)
  return {
    list: () => client.request<Loan[]>('/loans', { tenant: true }),
    get: (id: string) => client.request<Loan>(`/loans/${id}`, { tenant: true }),
    create: (input: LoanInput) => client.request<Loan>('/loans', { method: 'POST', body: json(input), tenant: true }),
    preview: (input: LoanInput) =>
      client.request<LoanPreview>('/loans/preview', { method: 'POST', body: json(input), tenant: true }),
    cancel: (id: string, reason: string) =>
      client.request<Loan>(`/loans/${id}/cancel`, { method: 'POST', body: json({ reason }), tenant: true }),
  }
}

export type LoanApi = ReturnType<typeof createLoanApi>
