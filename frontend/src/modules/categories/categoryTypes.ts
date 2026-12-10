import type { CategoryType } from '../../services/types'

export const CATEGORY_TYPES: readonly { type: CategoryType; label: string }[] = [
  { type: 'EXPENSE', label: 'Despesa' },
  { type: 'INCOME', label: 'Receita' },
]

/** Tipo vindo da URL (?tipo=INCOME); qualquer outro valor vira despesa. */
export function categoryTypeFromQuery(value: string | null): CategoryType {
  return value === 'INCOME' ? 'INCOME' : 'EXPENSE'
}
