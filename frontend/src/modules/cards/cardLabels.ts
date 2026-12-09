import type { CardBrand, InvoiceStatus } from '../../services/types'

export const CARD_BRANDS: readonly { brand: CardBrand; label: string }[] = [
  { brand: 'VISA', label: 'Visa' },
  { brand: 'MASTERCARD', label: 'Mastercard' },
  { brand: 'ELO', label: 'Elo' },
  { brand: 'AMEX', label: 'American Express' },
  { brand: 'HIPERCARD', label: 'Hipercard' },
  { brand: 'OTHER', label: 'Outra' },
]

export function brandLabel(brand: CardBrand): string {
  return CARD_BRANDS.find((option) => option.brand === brand)?.label ?? brand
}

/** Situação da fatura na tela (§12 item 81). */
export const INVOICE_STATUS_LABELS: Record<InvoiceStatus, string> = {
  OPEN: 'Aberta',
  CLOSED: 'Fechada',
  PARTIALLY_PAID: 'Parcial',
  PAID: 'Paga',
  OVERDUE: 'Atrasada',
}

const MONTHS = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro',
  'outubro', 'novembro', 'dezembro']

/** "2027-03" → "março". */
export function monthName(month: string): string {
  return MONTHS[Number(month.slice(5, 7)) - 1]
}

/** "2027-03" → "março/2027", como o servidor nomeia a fatura (§12 item 82). */
export function monthLabel(month: string): string {
  return `${monthName(month)}/${month.slice(0, 4)}`
}

/** O mês sem o ano quando é o ano de hoje: "março"; senão "março/2028". */
export function shortMonthLabel(month: string, today: string): string {
  return month.slice(0, 4) === today.slice(0, 4) ? monthName(month) : monthLabel(month)
}

/** "2027-01-03" → "03/01". */
export function dayMonth(date: string): string {
  return `${date.slice(8, 10)}/${date.slice(5, 7)}`
}
