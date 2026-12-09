import type { ApiClient } from './apiClient'
import type { ColumnMapping, ImportBatch, ImportRowInput } from './types'

/** Importação de extrato (docs/architecture.md §10.9): enviar, escolher as colunas, revisar, confirmar. */
export function createImportApi(client: ApiClient) {
  const json = (body: unknown) => JSON.stringify(body)
  return {
    listImports: () => client.request<ImportBatch[]>('/imports', { tenant: true }),
    getImport: (id: string) => client.request<ImportBatch>(`/imports/${id}`, { tenant: true }),
    upload: (accountId: string, file: File) => {
      const form = new FormData()
      form.append('accountId', accountId)
      form.append('file', file)
      return client.request<ImportBatch>('/imports', { method: 'POST', body: form, tenant: true })
    },
    map: (id: string, mapping: ColumnMapping) =>
      client.request<ImportBatch>(`/imports/${id}/mapping`, { method: 'PUT', body: json(mapping), tenant: true }),
    updateRow: (id: string, rowId: string, input: ImportRowInput) =>
      client.request<ImportBatch>(`/imports/${id}/rows/${rowId}`, { method: 'PATCH', body: json(input), tenant: true }),
    confirm: (id: string) => client.request<ImportBatch>(`/imports/${id}/confirm`, { method: 'POST', tenant: true }),
    cancel: (id: string) => client.request<ImportBatch>(`/imports/${id}/cancel`, { method: 'POST', tenant: true }),
  }
}

export type ImportApi = ReturnType<typeof createImportApi>
