import type { ApiClient } from './apiClient'
import type { Category } from './types'

export function createCategoryApi(client: ApiClient) {
  return {
    listCategories: () => client.request<Category[]>('/categories', { tenant: true }),
  }
}
