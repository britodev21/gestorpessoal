import { toCents } from '../../services/money'
import styles from './Charts.module.css'

const WIDTH = 240
const HEIGHT = 56
const PAD = 6

/**
 * Uma linha fina com a evolução de uma série (as receitas dos 6 meses), com um ponto no mês atual. É enfeite de
 * leitura rápida: os números estão na tabela do gráfico de fluxo, por isso fica escondida dos leitores de tela.
 */
export function Sparkline({ values }: { values: string[] }) {
  if (values.length < 2) return null
  const cents = values.map((value) => Number(toCents(value)))
  const max = Math.max(...cents)
  const min = Math.min(...cents)
  const span = max - min || 1
  const step = (WIDTH - PAD * 2) / (values.length - 1)
  const points = cents.map((value, index) => [PAD + index * step, PAD + (1 - (value - min) / span) * (HEIGHT - PAD * 2)])
  const path = points.map(([x, y], index) => `${index === 0 ? 'M' : 'L'}${x.toFixed(1)},${y.toFixed(1)}`).join(' ')
  const [lastX, lastY] = points[points.length - 1]

  return (
    <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} className={styles.spark} aria-hidden="true">
      <path d={path} className={styles.sparkLine} />
      <circle cx={lastX} cy={lastY} r={4} className={styles.sparkDot} />
    </svg>
  )
}
