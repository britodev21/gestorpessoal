import { addDays } from '../../services/dates'
import type { Category, Summary } from '../../services/types'

export const alimentacao: Category = {
  id: 'c9', name: 'Alimentação', type: 'EXPENSE', color: '#D0644A', icon: 'utensils', active: true,
}

/** Os dias de {@code from}, um a um, com zero; {@code expenses} troca a despesa de alguns (data → valor). */
function daysFrom(from: string, count: number, expenses: Record<string, string> = {},
  incomes: Record<string, string> = {}): Summary['days'] {
  return Array.from({ length: count }, (_, index) => {
    const date = addDays(from, index)
    return { date, income: incomes[date] ?? '0.00', expense: expenses[date] ?? '0.00' }
  })
}

/** Janeiro de 2027 visto em 15/01, como o cenário do servidor (SummaryApiTest). */
export const january: Summary = {
  period: 'MONTH', from: '2027-01-01', to: '2027-01-31', today: '2027-01-15',
  income: '5000.00', expense: '580.00', result: '4420.00',
  previous: { from: '2026-12-01', to: '2026-12-31', income: '4000.00', expense: '725.00' },
  days: daysFrom('2027-01-01', 31, { '2027-01-06': '200.00', '2027-01-12': '80.00', '2027-01-15': '300.00' },
    { '2027-01-05': '5000.00' }),
  categories: [{ categoryId: 'c9', amount: '380.00' }, { categoryId: 'c1', amount: '200.00' }],
}

export const december: Summary = {
  ...january,
  from: '2026-12-01', to: '2026-12-31', income: '4000.00', expense: '725.00', result: '3275.00',
  previous: { from: '2026-11-01', to: '2026-11-30', income: '0.00', expense: '0.00' },
  days: daysFrom('2026-12-01', 31, { '2026-12-10': '725.00' }, { '2026-12-05': '4000.00' }),
  categories: [{ categoryId: 'c1', amount: '725.00' }],
}

export const week: Summary = {
  ...january,
  period: 'WEEK', from: '2027-01-11', to: '2027-01-17', income: '0.00', expense: '380.00', result: '-380.00',
  previous: { from: '2027-01-04', to: '2027-01-10', income: '5000.00', expense: '200.00' },
  days: daysFrom('2027-01-11', 7, { '2027-01-12': '80.00', '2027-01-15': '300.00' }),
  categories: [{ categoryId: 'c9', amount: '380.00' }],
}

export const today: Summary = {
  ...january,
  period: 'DAY', from: '2027-01-15', to: '2027-01-15', income: '0.00', expense: '300.00', result: '-300.00',
  previous: { from: '2027-01-14', to: '2027-01-14', income: '0.00', expense: '0.00' },
  days: daysFrom('2027-01-15', 1, { '2027-01-15': '300.00' }),
  categories: [{ categoryId: 'c9', amount: '300.00' }],
}

export const emptyMonth: Summary = {
  ...january,
  income: '0.00', expense: '0.00', result: '0.00',
  previous: { from: '2026-12-01', to: '2026-12-31', income: '0.00', expense: '0.00' },
  days: daysFrom('2027-01-01', 31),
  categories: [],
}
