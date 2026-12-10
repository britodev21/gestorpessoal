import type { EntryPage, ScheduledEntry } from '../../services/types'

const base = {
  issueDate: null,
  accountId: null,
  notes: null,
  canceledAt: null,
  cancelReason: null,
  settlements: null,
  paidAmount: '0.00',
  sourceType: 'MANUAL',
  recurrenceRuleId: null,
  installmentPlanId: null,
  installmentNumber: null,
  invoiceId: null,
  creditCardId: null,
} as const

/** Lançamentos previstos de exemplo (categorias de categoryFixtures, contas de accountFixtures). */
export const aluguel: ScheduledEntry = {
  ...base, id: 'e1', direction: 'OUT', status: 'PENDING', description: 'Aluguel', amount: '1500.00',
  remainingAmount: '1500.00', dueDate: '2026-12-10', categoryId: 'c1', accountId: 'a1',
}

export const luz: ScheduledEntry = {
  ...base, id: 'e2', direction: 'OUT', status: 'OVERDUE', description: 'Luz', amount: '200.00',
  remainingAmount: '200.00', dueDate: '2026-12-01', categoryId: 'c1',
}

export const internet: ScheduledEntry = {
  ...base, id: 'e3', direction: 'OUT', status: 'PARTIALLY_PAID', description: 'Internet', amount: '100.00',
  paidAmount: '40.00', remainingAmount: '60.00', dueDate: '2026-12-15', categoryId: 'c1',
}

export const salarioPrevisto: ScheduledEntry = {
  ...base, id: 'e4', direction: 'IN', status: 'PAID', description: 'Salário', amount: '5000.00',
  paidAmount: '5000.00', remainingAmount: '0.00', dueDate: '2026-12-05', categoryId: 'c2',
}

/** O lançamento a pagar da fatura de fevereiro/2027 do cartão Nubank (k1): sem categoria (RN-94). */
export const faturaFevereiro: ScheduledEntry = {
  ...base, id: 'e9', direction: 'OUT', status: 'PENDING', sourceType: 'INVOICE', description: 'Fatura Nubank — fevereiro/2027',
  amount: '1240.00', remainingAmount: '1240.00', dueDate: '2027-02-10', categoryId: null, accountId: null,
  invoiceId: 'i2', creditCardId: 'k1',
}

/** Uma página da lista, com totais padrão. */
export function entryPageOf(items: ScheduledEntry[], extra: Partial<EntryPage> = {}): EntryPage {
  return {
    items, page: 0, size: 50, totalItems: items.length, totalPages: 1,
    totals: { open: '1760.00', overdue: '200.00' }, ...extra,
  }
}
