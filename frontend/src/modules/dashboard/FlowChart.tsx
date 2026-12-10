import { formatMonth, shortMonth } from '../../services/dates'
import { formatMoney, toCents } from '../../services/money'
import type { Dashboard } from '../../services/types'
import styles from './Charts.module.css'

const WIDTH = 320
const HEIGHT = 160
const LABELS = 20
/** Espaço acima das barras para o balão do mês atual. */
const HEADROOM = 34
const BAR = 14
const GAP = 2
const RADIUS = 4
const BUBBLE_HEIGHT = 20
const CHAR_WIDTH = 6.6

const whole = new Intl.NumberFormat('pt-BR', {
  style: 'currency', currency: 'BRL', minimumFractionDigits: 0, maximumFractionDigits: 0,
})

/** Barra com o topo arredondado e a base reta, apoiada na linha de base. */
function barPath(x: number, base: number, height: number): string {
  if (height <= 0) return ''
  const r = Math.min(RADIUS, height, BAR / 2)
  const top = base - height
  return `M${x},${base} V${top + r} Q${x},${top} ${x + r},${top} H${x + BAR - r} Q${x + BAR},${top} ${x + BAR},${top + r} V${base} Z`
}

/** "+R$ 4.420" ou "−R$ 250": o resultado do mês (receitas menos despesas) em reais inteiros. */
function resultLabel(income: string, expense: string): string {
  const cents = toCents(income) - toCents(expense)
  const sign = cents < 0n ? '−' : '+'
  const abs = cents < 0n ? -cents : cents
  return `${sign}${whole.format(Number(abs) / 100)}`
}

/**
 * Receitas × despesas dos últimos 6 meses em barras agrupadas (RN-40), num eixo só. O mês atual (o último) fica em
 * destaque, com o resultado num balão, e os anteriores ficam apagados (decisão 95). A dica de cada barra diz o mês e o
 * valor; a tabela escondida tem os mesmos números para quem usa leitor de tela (decisão 88).
 */
export function FlowChart({ flow }: { flow: Dashboard['monthlyFlow'] }) {
  const values = flow.flatMap((month) => [toCents(month.income), toCents(month.expense)])
  const max = values.reduce((a, b) => (b > a ? b : a), 1n)
  const base = HEIGHT - LABELS
  const plot = base - HEADROOM
  const group = WIDTH / Math.max(flow.length, 1)
  const height = (cents: bigint) => (Number(cents) / Number(max)) * plot
  const last = flow.length - 1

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
          const current = index === last
          const mark = current ? { 'data-current': 'true' } : { 'data-past': 'true' }
          return (
            <g key={month.month}>
              <path data-series="income" {...mark} className={`${styles.income} ${current ? '' : styles.past}`}
                d={barPath(center - BAR - GAP / 2, base, height(toCents(month.income)))}>
                <title>{`${label} · Receitas ${formatMoney(month.income)}`}</title>
              </path>
              <path data-series="expense" {...mark} className={`${styles.expense} ${current ? '' : styles.past}`}
                d={barPath(center + GAP / 2, base, height(toCents(month.expense)))}>
                <title>{`${label} · Despesas ${formatMoney(month.expense)}`}</title>
              </path>
              <text data-axis x={center} y={HEIGHT - 5} textAnchor="middle"
                className={current ? `${styles.axisLabel} ${styles.axisCurrent}` : styles.axisLabel}>
                {shortMonth(month.month)}
              </text>
            </g>
          )
        })}
        {last >= 0 && (
          <Bubble text={resultLabel(flow[last].income, flow[last].expense)} center={group * last + group / 2}
            top={base - Math.max(height(toCents(flow[last].income)), height(toCents(flow[last].expense)))} />
        )}
      </svg>
      <figcaption className={styles.legend}>
        <span><i className={`${styles.swatch} ${styles.incomeSwatch}`} aria-hidden="true" />Receitas</span>
        <span><i className={`${styles.swatch} ${styles.expenseSwatch}`} aria-hidden="true" />Despesas</span>
      </figcaption>
      {/* A tabela fica dentro de um bloco escondido: tabela não respeita largura de 1 px e alargava a página no tablet. */}
      <div className="visually-hidden">
        <table>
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
      </div>
    </figure>
  )
}

/** O balão com o resultado do mês atual, com a ponta sobre o mês e a caixa sempre dentro do gráfico. */
function Bubble({ text, center, top }: { text: string; center: number; top: number }) {
  const width = text.length * CHAR_WIDTH + 14
  const x = Math.min(Math.max(center - width / 2, 0), WIDTH - width)
  const y = Math.max(top - BUBBLE_HEIGHT - 8, 0)
  const tip = y + BUBBLE_HEIGHT
  return (
    <g data-bubble className={styles.bubble}>
      <rect x={x} y={y} width={width} height={BUBBLE_HEIGHT} rx={BUBBLE_HEIGHT / 2} />
      <path d={`M${center - 5},${tip} L${center},${tip + 5} L${center + 5},${tip} Z`} />
      <text x={x + width / 2} y={y + 14} textAnchor="middle">{text}</text>
    </g>
  )
}
