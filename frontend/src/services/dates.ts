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

/** O dia de um instante (ISO-8601) no fuso do espaço, como "dd/MM/aaaa". */
export function formatInstantDate(instant: string, timeZone: string = DEFAULT_TIMEZONE): string {
  const parts = new Intl.DateTimeFormat('en-US', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' })
    .formatToParts(new Date(instant))
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find((p) => p.type === type)?.value ?? ''
  return `${part('day')}/${part('month')}/${part('year')}`
}

/** "2026-12-07" → "07/12/2026", sem passar por Date (o fuso não muda o dia). */
export function formatDate(isoDate: string): string {
  const [year, month, day] = isoDate.split('-')
  return `${day}/${month}/${year}`
}
