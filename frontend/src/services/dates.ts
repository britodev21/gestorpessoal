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
