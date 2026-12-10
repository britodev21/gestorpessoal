import type { Account, CreditCard, Invoice } from '../../services/types'

/** Fatura de fevereiro/2027 do Nubank, ainda aberta, sem compras (a fatura atual de quem compra em 15/01/2027). */
export const emptyFebruary: Invoice = {
  month: '2027-02', closingDate: '2027-02-03', dueDate: '2027-02-10', totalAmount: '0.00', paidAmount: '0.00',
  remainingAmount: '0.00', credit: '0.00', status: 'OPEN', entryId: null, items: null,
}

/** Cartão Nubank (conta c1), limite 5.000, fecha dia 3 e vence dia 10, sem compras. */
export const nubankCard: CreditCard = {
  id: 'k1', accountId: 'c1', name: 'Nubank', brand: 'MASTERCARD', creditLimit: '5000.00', available: '5000.00',
  closingDay: 3, dueDay: 10, active: true, currentInvoice: emptyFebruary, invoices: null,
}

/** A conta do cartão Nubank, como GET /accounts devolve. */
export const nubankCardAccount: Account = {
  id: 'c1', name: 'Nubank', type: 'CREDIT_CARD', balance: '0.00', active: true, openingBalance: null,
}

/** Cartão Inter arquivado (conta c2). */
export const interCard: CreditCard = {
  ...nubankCard, id: 'k2', accountId: 'c2', name: 'Inter', brand: 'ELO', creditLimit: '800.00', available: '800.00',
  active: false,
}

export const interCardAccount: Account = { ...nubankCardAccount, id: 'c2', name: 'Inter', active: false }

/** Fatura de fevereiro com R$ 1.240,00 em compras, parte paga. */
export const februaryWithPurchases: Invoice = {
  ...emptyFebruary, totalAmount: '1240.00', paidAmount: '240.00', remainingAmount: '1000.00', status: 'CLOSED',
  entryId: 'e9',
}
