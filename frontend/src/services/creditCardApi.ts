import type { ApiClient } from './apiClient'
import type { CreditCard, CreditCardInput, Invoice, CarryOverInput, ChargeInput } from './types'

/** Cartões de crédito e faturas (docs/architecture.md §10.6). Arquivar e reativar são os da conta do cartão. */
export function createCreditCardApi(client: ApiClient) {
  const json = (body: unknown) => JSON.stringify(body)
  return {
    listCards: () => client.request<CreditCard[]>('/credit-cards', { tenant: true }),
    getCard: (id: string) => client.request<CreditCard>(`/credit-cards/${id}`, { tenant: true }),
    createCard: (input: CreditCardInput) =>
      client.request<CreditCard>('/credit-cards', { method: 'POST', body: json(input), tenant: true }),
    updateCard: (id: string, input: CreditCardInput) =>
      client.request<CreditCard>(`/credit-cards/${id}`, { method: 'PUT', body: json(input), tenant: true }),
    getInvoice: (cardId: string, month: string) =>
      client.request<Invoice>(`/credit-cards/${cardId}/invoices/${month}`, { tenant: true }),
    /** Encargo na fatura escolhida (RN-114). */
    charge: (cardId: string, month: string, input: ChargeInput) =>
      client.request<Invoice>(`/credit-cards/${cardId}/invoices/${month}/charges`,
        { method: 'POST', body: json(input), tenant: true }),
    /** Leva o saldo da fatura fechada para a seguinte (RN-115, RN-116). */
    carryOver: (cardId: string, month: string, input: CarryOverInput) =>
      client.request<Invoice>(`/credit-cards/${cardId}/invoices/${month}/carry-over`,
        { method: 'POST', body: json(input), tenant: true }),
  }
}

export type CreditCardApi = ReturnType<typeof createCreditCardApi>
