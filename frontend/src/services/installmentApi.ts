import type { ApiClient } from './apiClient'
import type { InstallmentPlan, InstallmentPlanInput } from './types'

/** Parcelamentos de boleto e carnê (architecture.md §10.5). */
export function createInstallmentApi(client: ApiClient) {
  const json = (body: unknown) => JSON.stringify(body)
  return {
    list: () => client.request<InstallmentPlan[]>('/installment-plans', { tenant: true }),
    get: (id: string) => client.request<InstallmentPlan>(`/installment-plans/${id}`, { tenant: true }),
    create: (input: InstallmentPlanInput) =>
      client.request<InstallmentPlan>('/installment-plans', { method: 'POST', body: json(input), tenant: true }),
    /** Cancela com motivo; as parcelas sem quitação são canceladas (RN-35). */
    cancel: (id: string, reason: string) =>
      client.request<InstallmentPlan>(`/installment-plans/${id}/cancel`,
        { method: 'POST', body: json({ reason }), tenant: true }),
  }
}

export type InstallmentApi = ReturnType<typeof createInstallmentApi>
