/** Fuso padrão dos espaços financeiros (tenants.timezone). */
export const DEFAULT_TIMEZONE = 'America/Campo_Grande'

/**
 * A data de hoje no fuso do espaço financeiro (RN-80), no formato da API (aaaa-mm-dd). Um fuso
 * desconhecido pelo navegador cai no fuso padrão.
 */
export function todayIn(timeZone: string = DEFAULT_TIMEZONE): string {
  let parts: Intl.DateTimeFormatPart[]
  try {
    parts = new Intl.DateTimeFormat('en-US', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' })
      .formatToParts(new Date())
  } catch {
    return timeZone === DEFAULT_TIMEZONE ? '' : todayIn(DEFAULT_TIMEZONE)
  }
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find((p) => p.type === type)?.value ?? ''
  return `${part('year')}-${part('month')}-${part('day')}`
}

/**
 * O fuso do aparelho (IANA), que o sistema acerta sozinho pela rede ou pela localização. Vai no
 * cadastro para o espaço novo nascer nesse fuso (RN-60); o backend usa o padrão se não reconhecer.
 */
export function deviceTimeZone(): string | undefined {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || undefined
  } catch {
    return undefined
  }
}

/** O mês atual no fuso do espaço, no formato aaaa-mm. */
export function currentMonthIn(timeZone?: string): string {
  return todayIn(timeZone).slice(0, 7)
}

/** Diz se o texto é um mês no formato aaaa-mm. */
export function isMonth(value: string | null): value is string {
  return value !== null && /^\d{4}-(0[1-9]|1[0-2])$/.test(value)
}

function monthParts(month: string): [number, number] {
  const [year, monthNumber] = month.split('-').map(Number)
  return [year, monthNumber]
}

/** Primeiro e último dia do mês (aaaa-mm), no formato da API. */
export function monthRange(month: string): { from: string; to: string } {
  const [year, monthNumber] = monthParts(month)
  const lastDay = new Date(Date.UTC(year, monthNumber, 0)).getUTCDate()
  return { from: `${month}-01`, to: `${month}-${String(lastDay).padStart(2, '0')}` }
}

/** O mês {@code delta} meses antes (negativo) ou depois (positivo). */
export function shiftMonth(month: string, delta: number): string {
  const [year, monthNumber] = monthParts(month)
  const shifted = new Date(Date.UTC(year, monthNumber - 1 + delta, 1))
  return `${shifted.getUTCFullYear()}-${String(shifted.getUTCMonth() + 1).padStart(2, '0')}`
}

const monthFormat = new Intl.DateTimeFormat('pt-BR', { month: 'long', year: 'numeric', timeZone: 'UTC' })

/** "2026-12" → "dezembro de 2026". */
export function formatMonth(month: string): string {
  const [year, monthNumber] = monthParts(month)
  return monthFormat.format(new Date(Date.UTC(year, monthNumber - 1, 1)))
}

const SHORT_MONTHS = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez']

/** "2026-12" → "dez". */
export function shortMonth(month: string): string {
  return SHORT_MONTHS[monthParts(month)[1] - 1]
}

/** O dia de um instante (ISO-8601) no fuso do espaço, como "dd/MM/aaaa". */
export function formatInstantDate(instant: string, timeZone: string = DEFAULT_TIMEZONE): string {
  const parts = new Intl.DateTimeFormat('en-US', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' })
    .formatToParts(new Date(instant))
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find((p) => p.type === type)?.value ?? ''
  return `${part('day')}/${part('month')}/${part('year')}`
}

function dateParts(isoDate: string): [number, number, number] {
  const [year, month, day] = isoDate.split('-').map(Number)
  return [year, month, day]
}

function isoDate(year: number, month: number, day: number): string {
  return `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`
}

/** A data (aaaa-mm-dd) {@code days} dias depois (negativo: antes). */
export function addDays(date: string, days: number): string {
  const [year, month, day] = dateParts(date)
  const shifted = new Date(Date.UTC(year, month - 1, day + days))
  return isoDate(shifted.getUTCFullYear(), shifted.getUTCMonth() + 1, shifted.getUTCDate())
}

/**
 * A data {@code months} meses depois, no mesmo dia; se o mês não tiver esse dia, o último dia do mês
 * (31/01 + 1 mês = 28/02), como o backend (RN-21, RN-33).
 */
export function addMonths(date: string, months: number): string {
  const [year, month, day] = dateParts(date)
  const total = year * 12 + (month - 1) + months
  const targetYear = Math.floor(total / 12)
  const targetMonth = total - targetYear * 12 + 1
  const lastDay = new Date(Date.UTC(targetYear, targetMonth, 0)).getUTCDate()
  return isoDate(targetYear, targetMonth, Math.min(day, lastDay))
}

/** A data {@code years} anos depois; 29/02 vira 28/02 em ano não bissexto. */
export function addYears(date: string, years: number): string {
  return addMonths(date, years * 12)
}

/** "2026-12-07" → "07/12/2026", sem passar por Date (o fuso não muda o dia). */
export function formatDate(isoDate: string): string {
  const [year, month, day] = isoDate.split('-')
  return `${day}/${month}/${year}`
}
