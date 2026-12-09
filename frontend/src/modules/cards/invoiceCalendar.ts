import { shiftMonth } from '../../services/dates'
import type { CreditCard } from '../../services/types'

/**
 * Datas da fatura (RN-92) e em que faturas cai uma compra (RN-93), como o servidor calcula (InvoiceCalendar). Só
 * para a dica da tela: quem decide é o servidor, que conhece as datas gravadas de todas as faturas.
 */

/** O dia do mês ("aaaa-mm"); dia inexistente vira o último do mês. */
function dayOf(month: string, day: number): string {
  const [year, monthNumber] = month.split('-').map(Number)
  const lastDay = new Date(Date.UTC(year, monthNumber, 0)).getUTCDate()
  return `${month}-${String(Math.min(day, lastDay)).padStart(2, '0')}`
}

/** A fatura do mês vence no dia de vencimento dele. */
export function dueDate(month: string, dueDay: number): string {
  return dayOf(month, dueDay)
}

/** Fecha no dia de fechamento do mesmo mês, se ele vem antes do vencimento, ou no do mês anterior. */
export function closingDate(month: string, closingDay: number, dueDay: number): string {
  return dayOf(closingDay < dueDay ? month : shiftMonth(month, -1), closingDay)
}

/** O primeiro mês, do mês da compra até dois depois, cuja fatura fecha depois da compra. */
export function firstMonth(purchase: string, closingOf: (month: string) => string): string {
  let month = purchase.slice(0, 7)
  for (let i = 0; i < 2; i++, month = shiftMonth(month, 1)) {
    if (closingOf(month) > purchase) return month
  }
  return month
}

/**
 * Os meses das faturas de uma compra em {@code count} parcelas. A fatura atual do cartão vale com a data gravada;
 * as outras, com os dias atuais (decisão 80).
 */
export function purchaseMonths(card: Pick<CreditCard, 'closingDay' | 'dueDay' | 'currentInvoice'>, purchase: string,
  count: number): string[] {
  const closingOf = (month: string) => (month === card.currentInvoice.month
    ? card.currentInvoice.closingDate
    : closingDate(month, card.closingDay, card.dueDay))
  const first = firstMonth(purchase, closingOf)
  return Array.from({ length: count }, (_, k) => shiftMonth(first, k))
}
