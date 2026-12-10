import { shortMonth } from '../../services/dates'
import { toCents } from '../../services/money'

export interface Trend {
  direction: 'up' | 'down' | 'same'
  percent: number
  /** "↑ 8% vs nov": a seta e o texto dizem a direção, nunca só a cor (decisão 94). */
  label: string
}

const ARROWS = { up: '↑', down: '↓', same: '=' } as const

/**
 * A variação do mês contra o mês anterior inteiro (decisão 93), em porcentagem inteira. Sem mês anterior ou com ele
 * zerado não há com o que comparar: devolve `null` e o selo não aparece.
 */
export function trend(current: string, previous: string | undefined, previousMonth: string | undefined): Trend | null {
  if (previous === undefined || previousMonth === undefined) return null
  return change(current, previous, shortMonth(previousMonth))
}

/**
 * A variação de {@code current} contra {@code previous}, com o rótulo "↑ 8% vs {@code against}"; sem
 * {@code against}, só "↑ 8%" (quem chama diz a base à parte). Com o anterior zerado não há com o que comparar:
 * devolve `null`.
 */
export function change(current: string, previous: string, against?: string): Trend | null {
  const before = Number(toCents(previous))
  if (before === 0) return null
  const difference = Number(toCents(current)) - before
  const percent = Math.round((Math.abs(difference) * 100) / Math.abs(before))
  const direction = percent === 0 ? 'same' : difference > 0 ? 'up' : 'down'
  const label = `${ARROWS[direction]} ${percent}%`
  return { direction, percent, label: against ? `${label} vs ${against}` : label }
}
