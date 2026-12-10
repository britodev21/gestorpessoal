import type { ImportRow, ImportRowStatus } from '../../services/types'

/** Os filtros da revisão, em pílulas, com a contagem de cada um (§10.9). */
export type RowFilter = 'ALL' | ImportRowStatus

export const FILTERS: { value: RowFilter; label: string }[] = [
  { value: 'ALL', label: 'Todas' },
  { value: 'VALID', label: 'Para importar' },
  { value: 'IMPORTED', label: 'Importadas' },
  { value: 'IGNORED', label: 'Ignoradas' },
  { value: 'DUPLICATE', label: 'Já importadas' },
  { value: 'INVALID', label: 'Com erro' },
]

/** Sem acentos, em minúsculas e com os espaços colapsados, como no backend (RN-54). */
export function normalize(text: string | null): string {
  return (text ?? '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replace(/\s+/g, ' ').trim()
}

/** Linhas válidas com a mesma descrição e direção que ainda estão com outro tipo ou categoria. */
export function similarRows(row: ImportRow, rows: ImportRow[]): ImportRow[] {
  const key = normalize(row.description)
  return rows.filter((other) => other.id !== row.id && other.status === 'VALID' && other.direction === row.direction
    && normalize(other.description) === key
    && (other.rowType !== row.rowType || other.categoryId !== row.categoryId
      || other.counterpartAccountId !== row.counterpartAccountId))
}

/** O que falta para a linha poder ser importada, ou nulo (RN-52a). */
export function missingOf(row: ImportRow): string | null {
  if (row.status !== 'VALID') return null
  switch (row.rowType) {
    case 'INCOME':
    case 'EXPENSE':
      return row.categoryId ? null : 'Falta escolher a categoria.'
    case 'TRANSFER':
      return row.counterpartAccountId ? null : 'Falta escolher a outra conta.'
    case 'SETTLEMENT':
      return row.scheduledEntryId ? null : 'Falta escolher o lançamento previsto.'
    default:
      return null
  }
}

/** "rows[12]" → 12; o resto não é de linha. */
export function rowNumberOf(key: string): number | null {
  const match = /^rows\[(\d+)]$/.exec(key)
  return match ? Number(match[1]) : null
}
