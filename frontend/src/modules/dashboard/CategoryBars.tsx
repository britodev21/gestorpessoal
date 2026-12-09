import { formatMoney, fromCents, toCents } from '../../services/money'
import type { Category, Dashboard } from '../../services/types'
import styles from './Charts.module.css'

const SHOWN = 6

interface Row {
  key: string
  name: string
  color: string | null
  cents: bigint
}

/**
 * Despesas do mês por categoria (RN-17, RN-40): as 6 maiores e "Outras" (decisão 87), em barras horizontais de uma
 * cor só; a identidade fica no nome e na bolinha com a cor da categoria. O valor vai escrito em cada linha.
 */
export function CategoryBars({ items, categories }: { items: Dashboard['expensesByCategory']; categories: Category[] }) {
  if (items.length === 0) return <p className={styles.emptyNote}>Nenhuma despesa neste mês.</p>
  const rows: Row[] = items.slice(0, SHOWN).map((item) => {
    const category = categories.find((option) => option.id === item.categoryId)
    return { key: item.categoryId, name: category?.name ?? 'Sem categoria', color: category?.color ?? null,
      cents: toCents(item.amount) }
  })
  const rest = items.slice(SHOWN).reduce((sum, item) => sum + toCents(item.amount), 0n)
  if (rest > 0n) rows.push({ key: 'outras', name: 'Outras', color: null, cents: rest })
  const max = rows.reduce((top, row) => (row.cents > top ? row.cents : top), 1n)

  return (
    <ul className={styles.bars} aria-label="Despesas do mês por categoria">
      {rows.map((row) => (
        <li key={row.key} className={styles.barRow}>
          <span className={styles.barName}>
            <i className={styles.dot} style={row.color ? { backgroundColor: row.color } : undefined} aria-hidden="true" />
            {row.name}
          </span>
          <span className={styles.barValue}>{formatMoney(fromCents(row.cents))}</span>
          <span className={styles.track} aria-hidden="true">
            <span className={styles.fill} style={{ width: `${Math.max(2, Number((row.cents * 1000n) / max) / 10)}%` }} />
          </span>
        </li>
      ))}
    </ul>
  )
}
