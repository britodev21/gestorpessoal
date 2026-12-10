import type { ApiClient } from './apiClient'
import type { Category, CategoryInput } from './types'

export function createCategoryApi(client: ApiClient) {
  const json = (body: unknown) => JSON.stringify(body)
  return {
    listCategories: () => client.request<Category[]>('/categories', { tenant: true }),
    getCategory: (id: string) => client.request<Category>(`/categories/${id}`, { tenant: true }),
    createCategory: (input: CategoryInput) =>
      client.request<Category>('/categories', { method: 'POST', body: json(input), tenant: true }),
    updateCategory: (id: string, input: CategoryInput) =>
      client.request<Category>(`/categories/${id}`, { method: 'PUT', body: json(input), tenant: true }),
    archiveCategory: (id: string) =>
      client.request<Category>(`/categories/${id}/archive`, { method: 'POST', tenant: true }),
    reactivateCategory: (id: string) =>
      client.request<Category>(`/categories/${id}/reactivate`, { method: 'POST', tenant: true }),
    deleteCategory: (id: string) => client.request<void>(`/categories/${id}`, { method: 'DELETE', tenant: true }),
  }
}

export type CategoryApi = ReturnType<typeof createCategoryApi>
