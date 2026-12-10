import type { Loan, LoanStatus, LoanSystem } from '../../services/types'

export const LOAN_STATUS_LABELS: Record<LoanStatus, string> = {
  ACTIVE: 'Ativo',
  PAID_OFF: 'Quitado',
  CANCELED: 'Cancelado',
}

export const LOAN_SYSTEMS: { value: LoanSystem; label: string }[] = [
  { value: 'PRICE', label: 'Price (parcela fixa)' },
  { value: 'SAC', label: 'SAC (amortização fixa)' },
  { value: 'FIXED', label: 'Parcela informada' },
]

/** "0.014900" → "1,49": a taxa mensal em fração mostrada em porcentagem, com até 4 casas. */
export function ratePercent(rate: string): string {
  return (Number(rate) * 100).toLocaleString('pt-BR', { maximumFractionDigits: 4 })
}

/** "1,49" → "0.014900"; nulo se não for um número maior ou igual a zero. */
export function rateFraction(text: string): string | null {
  const value = Number(text.trim().replace(/\./g, '').replace(',', '.'))
  if (!text.trim() || Number.isNaN(value) || value < 0) return null
  return (value / 100).toFixed(6)
}

/** "Price 1,49% a.m.", "SAC 2% a.m." ou "Parcela informada". */
export function systemLine(loan: Pick<Loan, 'system' | 'interestRate'>): string {
  if (loan.system === 'FIXED' || loan.interestRate === null) return 'Parcela informada'
  return `${loan.system === 'PRICE' ? 'Price' : 'SAC'} ${ratePercent(loan.interestRate)}% a.m.`
}
