import type { Allocation, Transaction, TransactionPage } from '../../services/types'

const base = {
  destinationAccountId: null,
  categoryId: null,
  paymentMethod: null,
  notes: null,
  canceledAt: null,
  cancelReason: null,
  status: 'POSTED',
  allocations: [] as Allocation[],
} as const

/** Movimentações de exemplo para os testes (contas de accountFixtures, categorias de categoryFixtures). */
export const mercado: Transaction = {
  ...base, id: 't1', type: 'EXPENSE', accountId: 'a1', categoryId: 'c1', amount: '230.00', date: '2026-12-04',
  description: 'Mercado', paymentMethod: 'PIX',
}

export const salarioRecebido: Transaction = {
  ...base, id: 't2', type: 'INCOME', accountId: 'a1', categoryId: 'c2', amount: '5000.00', date: '2026-12-05',
  description: 'Salário',
}

export const saque: Transaction = {
  ...base, id: 't3', type: 'TRANSFER', accountId: 'a1', destinationAccountId: 'a2', amount: '200.00',
  date: '2026-12-03', description: 'Saque',
}

export const uberCancelado: Transaction = {
  ...base, id: 't4', type: 'EXPENSE', accountId: 'a1', categoryId: 'c1', amount: '25.00', date: '2026-12-01',
  description: 'Uber', status: 'CANCELED', canceledAt: '2026-12-02T13:00:00Z', cancelReason: 'Lançado em dobro',
}

/** Saldos iniciais das contas de exemplo (nubank.openingBalance e carteira.openingBalance em accountFixtures). */
export const saldoInicialNubank: Transaction = {
  ...base, id: 't0', type: 'OPENING_BALANCE', accountId: 'a1', amount: '2000.00', date: '2026-12-01',
  description: 'Saldo inicial',
}

export const saldoInicialCarteira: Transaction = {
  ...base, id: 't5', type: 'OPENING_BALANCE', accountId: 'a2', amount: '-150.50', date: '2026-12-01',
  description: 'Saldo inicial',
}

/** Uma página da lista, com totais padrão. */
export function pageOf(items: Transaction[], extra: Partial<TransactionPage> = {}): TransactionPage {
  return {
    items, page: 0, size: 50, totalItems: items.length, totalPages: 1,
    totals: { income: '5000.00', expense: '230.00' }, ...extra,
  }
}
