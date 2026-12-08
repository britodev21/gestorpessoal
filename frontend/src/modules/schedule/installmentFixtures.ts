import type { InstallmentPlan, ScheduledEntry } from '../../services/types'
import { aluguel } from './scheduleFixtures'

/** Geladeira de R$ 1.000,00 em 3x; a 2ª parcela foi renegociada (valor e vencimento). */
export const geladeira: InstallmentPlan = {
  id: 'p1', description: 'Geladeira', totalAmount: '1000.00', installmentCount: 3, firstDueDate: '2027-01-31',
  categoryId: 'c1', accountId: null, status: 'ACTIVE', paidCount: 1, nextDueDate: '2027-03-05', cancelReason: null,
  installments: null,
}

export const geladeiraDetalhe: InstallmentPlan = {
  ...geladeira,
  installments: [
    { number: 1, amount: '333.34', dueDate: '2027-01-31',
      entry: { id: 'e21', amount: '333.34', dueDate: '2027-01-31', status: 'PAID' } },
    { number: 2, amount: '333.33', dueDate: '2027-02-28',
      entry: { id: 'e22', amount: '310.00', dueDate: '2027-03-05', status: 'PENDING' } },
    { number: 3, amount: '333.33', dueDate: '2027-03-31',
      entry: { id: 'e23', amount: '333.33', dueDate: '2027-03-31', status: 'PENDING' } },
  ],
}

/** Curso cancelado. */
export const cursoCancelado: InstallmentPlan = {
  id: 'p2', description: 'Curso', totalAmount: '600.00', installmentCount: 4, firstDueDate: '2026-10-10',
  categoryId: 'c1', accountId: null, status: 'CANCELED', paidCount: 2, nextDueDate: null,
  cancelReason: 'Desisti do curso', installments: null,
}

/** Sofá quitado. */
export const sofaConcluido: InstallmentPlan = {
  id: 'p3', description: 'Sofá', totalAmount: '1200.00', installmentCount: 2, firstDueDate: '2026-09-15',
  categoryId: 'c1', accountId: null, status: 'FINISHED', paidCount: 2, nextDueDate: null, cancelReason: null,
  installments: null,
}

/** A 2ª parcela da geladeira, como lançamento previsto. */
export const geladeiraParcela2: ScheduledEntry = {
  ...aluguel, id: 'e22', description: 'Geladeira (2/3)', amount: '310.00', remainingAmount: '310.00',
  dueDate: '2027-03-05', sourceType: 'INSTALLMENT', installmentPlanId: 'p1', installmentNumber: 2,
}
