import type { ApiClient } from './apiClient'
import type { Transaction, TransactionFilters, TransactionInput, TransactionPage, RefundInput } from './types'

/** Query string da lista, só com os filtros definidos, sempre na mesma ordem. */
function queryOf(filters: TransactionFilters): string {
  const params = new URLSearchParams()
  const entries: [string, string | number | boolean | undefined][] = [
    ['from', filters.from],
    ['to', filters.to],
    ['accountId', filters.accountId],
    ['categoryId', filters.categoryId],
    ['type', filters.type],
    ['includeCanceled', filters.includeCanceled ? true : undefined],
    ['page', filters.page],
    ['size', filters.size],
  ]
  for (const [name, value] of entries) {
    if (value !== undefined && value !== '') params.set(name, String(value))
  }
  return params.toString()
}

export function createTransactionApi(client: ApiClient) {
  const json = (body: unknown) => JSON.stringify(body)
  return {
    listTransactions: (filters: TransactionFilters = {}) =>
      client.request<TransactionPage>(`/transactions?${queryOf(filters)}`, { tenant: true }),
    getTransaction: (id: string) => client.request<Transaction>(`/transactions/${id}`, { tenant: true }),
    createTransaction: (input: TransactionInput) =>
      client.request<Transaction>('/transactions', { method: 'POST', body: json(input), tenant: true }),
    updateTransaction: (id: string, input: TransactionInput) =>
      client.request<Transaction>(`/transactions/${id}`, { method: 'PUT', body: json(input), tenant: true }),
    /** Estorno de uma compra no cartão (RN-110). */
    refund: (id: string, input: RefundInput) =>
      client.request<Transaction>(`/transactions/${id}/refunds`, { method: 'POST', body: json(input), tenant: true }),
    cancelTransaction: (id: string, reason: string) =>
      client.request<Transaction>(`/transactions/${id}/cancel`, { method: 'POST', body: json({ reason }), tenant: true }),
  }
}

export type TransactionApi = ReturnType<typeof createTransactionApi>
