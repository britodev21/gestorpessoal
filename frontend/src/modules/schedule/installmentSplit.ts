import { addMonths } from '../../services/dates'
import { fromCents, toCents } from '../../services/money'

export type SplitMode = 'total' | 'installment'

export interface InstallmentPart {
  number: number
  amount: string
  dueDate: string
}

export const MAX_INSTALLMENTS = 480

/**
 * A prévia das parcelas, com as regras do servidor (RN-31 a RN-33): pelo total, a parcela base é o total ÷ N
 * truncado em centavos e o resto vai para a 1ª; pela parcela, o total é parcela × N. Vencimentos mensais, com o
 * último dia do mês quando o dia não existe. Nulo se a parcela ficar abaixo de R$ 0,01 ou N fora de 1 a 480.
 */
export function splitInstallments(mode: SplitMode, amount: string, count: number, firstDueDate: string)
  : { total: string; parts: InstallmentPart[] } | null {
  if (!Number.isInteger(count) || count < 1 || count > MAX_INSTALLMENTS) return null
  const cents = toCents(amount)
  const size = BigInt(count)
  const base = mode === 'total' ? cents / size : cents
  if (base < 1n) return null
  const total = mode === 'total' ? cents : cents * size
  const first = total - base * (size - 1n)
  const parts = Array.from({ length: count }, (_, index) => ({
    number: index + 1,
    amount: fromCents(index === 0 ? first : base),
    dueDate: addMonths(firstDueDate, index),
  }))
  return { total: fromCents(total), parts }
}
