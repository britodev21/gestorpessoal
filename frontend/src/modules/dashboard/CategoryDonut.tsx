import { toCents } from '../../services/money'
import type { Category, Dashboard } from '../../services/types'
import styles from './Charts.module.css'

const SHOWN = 3
const SIZE = 112
const STROKE = 12
const RADIUS = (SIZE - STROKE) / 2
const CIRCUMFERENCE = 2 * Math.PI * RADIUS
/** O vão de 2 px entre as fatias, na cor do cartão. */
const GAP = 2

interface Slice {
  key: string
  name: string
  color: string | null
  cents: bigint
}

/**
 * Despesas do mês por categoria numa rosca (§10.8): as 3 maiores com a cor da categoria e o resto como "Outras", com
 * a fatia da maior no centro. A legenda diz o nome e a porcentagem de cada fatia, então a cor nunca é a única pista.
 */
export function CategoryDonut({ items, categories }: { items: Dashboard['expensesByCategory']; categories: Category[] }) {
  if (items.length === 0) return <p className={styles.emptyNote}>Nenhuma despesa neste mês.</p>
  const slices: Slice[] = items.slice(0, SHOWN).map((item) => {
    const category = categories.find((option) => option.id === item.categoryId)
    return { key: item.categoryId, name: category?.name ?? 'Sem categoria', color: category?.color ?? null,
      cents: toCents(item.amount) }
  })
  const rest = items.slice(SHOWN).reduce((sum, item) => sum + toCents(item.amount), 0n)
  if (rest > 0n) slices.push({ key: 'outras', name: 'Outras', color: null, cents: rest })
  const sum = Number(slices.reduce((acc, slice) => acc + slice.cents, 0n)) || 1

  let offset = 0
  const arcs = slices.map((slice) => {
    const share = Number(slice.cents) / sum
    const length = slices.length === 1 ? CIRCUMFERENCE : Math.max(share * CIRCUMFERENCE - GAP, 0)
    const arc = { ...slice, share, length, offset }
    offset += share * CIRCUMFERENCE
    return arc
  })

  return (
    <div className={styles.donutBlock}>
      <div className={styles.donut}>
        <svg viewBox={`0 0 ${SIZE} ${SIZE}`} aria-hidden="true">
          {arcs.map((arc) => (
            <circle key={arc.key} cx={SIZE / 2} cy={SIZE / 2} r={RADIUS} fill="none" strokeWidth={STROKE}
              className={arc.color ? undefined : styles.restArc} stroke={arc.color ?? 'currentColor'}
              strokeDasharray={`${arc.length} ${CIRCUMFERENCE - arc.length}`} strokeDashoffset={-arc.offset}
              transform={`rotate(-90 ${SIZE / 2} ${SIZE / 2})`} />
          ))}
        </svg>
        <p className={styles.donutCenter}>
          <span className={styles.donutValue}>{Math.round(arcs[0].share * 100)}%</span>
          <span className={styles.donutName}>{arcs[0].name}</span>
          <span className={styles.donutCaption}>maior gasto</span>
        </p>
      </div>
      <ul className={styles.donutLegend} aria-label="Despesas por categoria">
        {arcs.map((arc) => (
          <li key={arc.key}>
            <i className={arc.color ? styles.dot : `${styles.dot} ${styles.restDot}`}
              style={arc.color ? { backgroundColor: arc.color } : undefined} aria-hidden="true" />
            <span className={styles.legendName}>{arc.name}</span>
            <span className={styles.legendShare}>{Math.round(arc.share * 100)}%</span>
          </li>
        ))}
      </ul>
    </div>
  )
}
