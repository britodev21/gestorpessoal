import { formatMonth } from '../../services/dates'
import { formatMoney, toCents } from '../../services/money'
import type { Dashboard } from '../../services/types'
import styles from './Charts.module.css'

const SHORT_MONTHS = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez']
const WIDTH = 320
const HEIGHT = 150
const LABELS = 20
const BAR = 14
const GAP = 2
const RADIUS = 4

/** Barra com o topo arredondado e a base reta, apoiada na linha de base. */
function barPath(x: number, base: number, height: number): string {
  if (height <= 0) return ''
  const r = Math.min(RADIUS, height, BAR / 2)
  const top = base - height
  return `M${x},${base} V${top + r} Q${x},${top} ${x + r},${top} H${x + BAR - r} Q${x + BAR},${top} ${x + BAR},${top + r} V${base} Z`
}

/**
 * Receitas × despesas dos últimos 6 meses em barras agrupadas (RN-40), num eixo só. A dica de cada barra diz o mês e
 * o valor; a tabela escondida tem os mesmos números para quem usa leitor de tela (decisão 88).
 */
export function FlowChart({ flow }: { flow: Dashboard['monthlyFlow'] }) {
  const values = flow.flatMap((month) => [toCents(month.income), toCents(month.expense)])
  const max = values.reduce((a, b) => (b > a ? b : a), 1n)
  const base = HEIGHT - LABELS
  const plot = base - 8
  const group = WIDTH / flow.length
  const height = (cents: bigint) => (Number(cents) / Number(max)) * plot

  return (
    <figure className={styles.figure}>
      <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} className={styles.svg} aria-hidden="true">
        {[0, 0.5, 1].map((share) => (
          <line key={share} x1={0} x2={WIDTH} y1={base - share * plot} y2={base - share * plot}
            className={share === 0 ? styles.baseline : styles.grid} />
        ))}
        {flow.map((month, index) => {
          const center = group * index + group / 2
          const label = formatMonth(month.month)
          return (
            <g key={month.month}>
              <path data-series="income" className={styles.income}
                d={barPath(center - BAR - GAP / 2, base, height(toCents(month.income)))}>
                <title>{`${label} · Receitas ${formatMoney(month.income)}`}</title>
              </path>
              <path data-series="expense" className={styles.expense}
                d={barPath(center + GAP / 2, base, height(toCents(month.expense)))}>
                <title>{`${label} · Despesas ${formatMoney(month.expense)}`}</title>
              </path>
              <text x={center} y={HEIGHT - 5} textAnchor="middle" className={styles.axisLabel}>
                {SHORT_MONTHS[Number(month.month.slice(5, 7)) - 1]}
              </text>
            </g>
          )
        })}
      </svg>
      <figcaption className={styles.legend}>
        <span><i className={`${styles.swatch} ${styles.incomeSwatch}`} aria-hidden="true" />Receitas</span>
        <span><i className={`${styles.swatch} ${styles.expenseSwatch}`} aria-hidden="true" />Despesas</span>
      </figcaption>
      <table className="visually-hidden">
        <caption>Fluxo dos últimos 6 meses</caption>
        <thead>
          <tr><th scope="col">Mês</th><th scope="col">Receitas</th><th scope="col">Despesas</th></tr>
        </thead>
        <tbody>
          {flow.map((month) => (
            <tr key={month.month}>
              <th scope="row">{formatMonth(month.month)}</th>
              <td>{formatMoney(month.income)}</td>
              <td>{formatMoney(month.expense)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </figure>
  )
}
