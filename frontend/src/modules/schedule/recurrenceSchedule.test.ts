import { describe, expect, it } from 'vitest'
import { describeSchedule, occurrences } from './recurrenceSchedule'

/** As mesmas datas de RecurrenceScheduleTest (backend): a prévia da tela bate com o que o servidor gera. */
describe('occurrences', () => {
  it('mensal no dia 31 usa o último dia do mês e volta ao 31', () => {
    const rule = { frequency: 'MONTHLY', intervalCount: 1, startDate: '2027-01-31', endDate: null } as const
    expect(occurrences(rule, '2027-01-01', 5))
      .toEqual(['2027-01-31', '2027-02-28', '2027-03-31', '2027-04-30', '2027-05-31'])
  })

  it('anual em 29/02 cai em 28/02 nos anos não bissextos', () => {
    const rule = { frequency: 'YEARLY', intervalCount: 1, startDate: '2028-02-29', endDate: null } as const
    expect(occurrences(rule, '2029-01-01', 2)).toEqual(['2029-02-28', '2030-02-28'])
    expect(occurrences(rule, '2031-03-01', 1)).toEqual(['2032-02-29'])
  })

  it('semanal a cada 2 semanas a partir de uma data', () => {
    const rule = { frequency: 'WEEKLY', intervalCount: 2, startDate: '2026-12-08', endDate: null } as const
    expect(occurrences(rule, '2026-12-09', 2)).toEqual(['2026-12-22', '2027-01-05'])
  })

  it('diária com início no passado começa no dia pedido', () => {
    const rule = { frequency: 'DAILY', intervalCount: 1, startDate: '2020-01-01', endDate: null } as const
    expect(occurrences(rule, '2026-12-08', 3)).toEqual(['2026-12-08', '2026-12-09', '2026-12-10'])
  })

  it('para no fim', () => {
    const rule = { frequency: 'MONTHLY', intervalCount: 1, startDate: '2027-01-05', endDate: '2027-03-04' } as const
    expect(occurrences(rule, '2027-01-01', 3)).toEqual(['2027-01-05', '2027-02-05'])
  })
})

describe('describeSchedule', () => {
  it('descreve cada frequência', () => {
    expect(describeSchedule('DAILY', 1, '2026-12-08')).toBe('Todo dia')
    expect(describeSchedule('DAILY', 3, '2026-12-08')).toBe('A cada 3 dias')
    expect(describeSchedule('WEEKLY', 1, '2026-12-07')).toBe('Toda semana, às segundas')
    expect(describeSchedule('WEEKLY', 2, '2026-12-08')).toBe('A cada 2 semanas, às terças')
    expect(describeSchedule('WEEKLY', 1, '2026-12-06')).toBe('Toda semana, aos domingos')
    expect(describeSchedule('MONTHLY', 1, '2027-01-05')).toBe('Todo mês, dia 5')
    expect(describeSchedule('MONTHLY', 2, '2027-01-05')).toBe('A cada 2 meses, dia 5')
    expect(describeSchedule('YEARLY', 1, '2027-03-05')).toBe('Todo ano, em 5 de março')
    expect(describeSchedule('YEARLY', 2, '2027-03-05')).toBe('A cada 2 anos, em 5 de março')
  })

  it('avisa do fim de mês nos dias 29 a 31', () => {
    expect(describeSchedule('MONTHLY', 1, '2027-01-31')).toBe('Todo mês, dia 31 ou o último do mês')
    expect(describeSchedule('MONTHLY', 1, '2027-01-28')).toBe('Todo mês, dia 28')
    expect(describeSchedule('YEARLY', 1, '2028-02-29')).toBe('Todo ano, em 29 de fevereiro')
  })
})
