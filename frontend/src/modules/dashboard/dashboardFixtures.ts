import type { Dashboard } from '../../services/types'
import { aluguel, faturaFevereiro, internet } from '../schedule/scheduleFixtures'

/** O dashboard de 15/01/2027 do cenário do backend (DashboardApiTest), com dois atrasados a pagar. */
export const dashboard: Dashboard = {
  month: '2027-01',
  today: '2027-01-15',
  balance: '5720.00',
  openInvoices: '300.00',
  income: '5000.00',
  expense: '580.00',
  overdue: { payable: { count: 2, amount: '180.00' }, receivable: { count: 0, amount: '0.00' } },
  next7: { payable: '100.00', receivable: '0.00' },
  next30: { payable: '400.00', receivable: '500.00' },
  projectedDate: '2027-01-31',
  projectedBalance: '5440.00',
  expensesByCategory: [{ categoryId: 'c1', amount: '200.00' }],
  monthlyFlow: [
    { month: '2026-08', income: '4800.00', expense: '3100.00' },
    { month: '2026-09', income: '4800.00', expense: '2950.50' },
    { month: '2026-10', income: '5000.00', expense: '3320.00' },
    { month: '2026-11', income: '5000.00', expense: '2780.10' },
    { month: '2026-12', income: '6200.00', expense: '4010.00' },
    { month: '2027-01', income: '5000.00', expense: '580.00' },
  ],
  upcoming: [
    { ...aluguel, status: 'OVERDUE', dueDate: '2027-01-10' },
    { ...internet, dueDate: '2027-01-20' },
    faturaFevereiro,
  ],
}

/** Sem atrasados e sem nada em aberto. */
export const calmDashboard: Dashboard = {
  ...dashboard,
  overdue: { payable: { count: 0, amount: '0.00' }, receivable: { count: 0, amount: '0.00' } },
  upcoming: [],
}
