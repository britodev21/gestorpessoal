import { addDays, addMonths } from '../../services/dates'
import type { RecurrenceFrequency } from '../../services/types'

/** O que define as datas de uma recorrência. */
export interface ScheduleRule {
  frequency: RecurrenceFrequency
  intervalCount: number
  startDate: string
  endDate: string | null
}

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/

/** A ocorrência k: o início mais k × intervalo unidades, sempre a partir do início (RN-21). */
function occurrenceAt(rule: ScheduleRule, k: number): string {
  const steps = k * rule.intervalCount
  switch (rule.frequency) {
    case 'DAILY': return addDays(rule.startDate, steps)
    case 'WEEKLY': return addDays(rule.startDate, steps * 7)
    case 'MONTHLY': return addMonths(rule.startDate, steps)
    case 'YEARLY': return addMonths(rule.startDate, steps * 12)
  }
}

/** Quantas unidades da frequência, no máximo, cabem entre o início e a data (estimativa por baixo). */
function unitsBetween(rule: ScheduleRule, from: string): number {
  const [startYear, startMonth] = rule.startDate.split('-').map(Number)
  const [fromYear, fromMonth] = from.split('-').map(Number)
  const days = Math.floor((Date.parse(`${from}T00:00:00Z`) - Date.parse(`${rule.startDate}T00:00:00Z`)) / 86_400_000)
  switch (rule.frequency) {
    case 'DAILY': return days
    case 'WEEKLY': return Math.floor(days / 7)
    case 'MONTHLY': return (fromYear - startYear) * 12 + (fromMonth - startMonth) - 1
    case 'YEARLY': return fromYear - startYear - 1
  }
}

/**
 * As {@code count} primeiras ocorrências em {@code from} ou depois, sem passar do fim. As mesmas datas que o
 * servidor gera (RecurrenceSchedule): a tela mostra a prévia, o servidor decide.
 */
export function occurrences(rule: ScheduleRule, from: string, count: number): string[] {
  if (!ISO_DATE.test(rule.startDate) || !ISO_DATE.test(from) || !Number.isInteger(rule.intervalCount)
    || rule.intervalCount < 1) return []
  let k = from > rule.startDate ? Math.max(0, Math.floor(unitsBetween(rule, from) / rule.intervalCount) - 1) : 0
  const dates: string[] = []
  while (dates.length < count) {
    const date = occurrenceAt(rule, k)
    k += 1
    if (date < from) continue
    if (rule.endDate && date > rule.endDate) break
    dates.push(date)
  }
  return dates
}

const WEEKDAYS = ['aos domingos', 'às segundas', 'às terças', 'às quartas', 'às quintas', 'às sextas', 'aos sábados']
const MONTHS = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro',
  'novembro', 'dezembro']

/** A agenda em palavras: "Todo mês, dia 5", "A cada 2 semanas, às terças". */
export function describeSchedule(frequency: RecurrenceFrequency, intervalCount: number, startDate: string): string {
  const [year, month, day] = startDate.split('-').map(Number)
  const every = intervalCount === 1
  switch (frequency) {
    case 'DAILY':
      return every ? 'Todo dia' : `A cada ${intervalCount} dias`
    case 'WEEKLY': {
      const weekday = WEEKDAYS[new Date(Date.UTC(year, month - 1, day)).getUTCDay()]
      return `${every ? 'Toda semana' : `A cada ${intervalCount} semanas`}, ${weekday}`
    }
    case 'MONTHLY':
      return `${every ? 'Todo mês' : `A cada ${intervalCount} meses`}, dia ${day}${day >= 29 ? ' ou o último do mês' : ''}`
    case 'YEARLY':
      return `${every ? 'Todo ano' : `A cada ${intervalCount} anos`}, em ${day} de ${MONTHS[month - 1]}`
  }
}
