import type { Recurrence, ScheduledEntry } from '../../services/types'
import { aluguel } from './scheduleFixtures'

/** Internet todo dia 5, a pagar (categorias de categoryFixtures, contas de accountFixtures). */
export const internetMensal: Recurrence = {
  id: 'r1', direction: 'OUT', description: 'Internet', amount: '120.00', categoryId: 'c1', accountId: 'a1',
  frequency: 'MONTHLY', intervalCount: 1, startDate: '2026-12-05', endDate: null, nextOccurrence: '2027-03-05',
  active: true, entries: null,
}

/** Salário todo dia 5, a receber. */
export const salarioMensal: Recurrence = {
  id: 'r2', direction: 'IN', description: 'Salário', amount: '5000.00', categoryId: 'c2', accountId: null,
  frequency: 'MONTHLY', intervalCount: 1, startDate: '2026-12-05', endDate: null, nextOccurrence: '2027-03-05',
  active: true, entries: null,
}

/** Academia encerrada. */
export const academiaEncerrada: Recurrence = {
  id: 'r3', direction: 'OUT', description: 'Academia', amount: '90.00', categoryId: 'c1', accountId: null,
  frequency: 'MONTHLY', intervalCount: 1, startDate: '2026-06-10', endDate: null, nextOccurrence: null,
  active: false, entries: null,
}

/** Um lançamento gerado pela recorrência r1. */
export const internetJaneiro: ScheduledEntry = {
  ...aluguel, id: 'e10', description: 'Internet', amount: '120.00', remainingAmount: '120.00', dueDate: '2027-01-05',
  sourceType: 'RECURRENCE', recurrenceRuleId: 'r1',
}
