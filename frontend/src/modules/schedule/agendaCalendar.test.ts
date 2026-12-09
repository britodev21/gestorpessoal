import { describe, expect, it } from 'vitest'
import { dayTitle, weeksOf } from './agendaCalendar'

describe('agendaCalendar', () => {
  it('lays December 2026 out in five weeks starting on a Tuesday', () => {
    const weeks = weeksOf('2026-12')

    expect(weeks).toHaveLength(5)
    expect(weeks[0]).toEqual([null, null, '2026-12-01', '2026-12-02', '2026-12-03', '2026-12-04', '2026-12-05'])
    expect(weeks[4]).toEqual(['2026-12-27', '2026-12-28', '2026-12-29', '2026-12-30', '2026-12-31', null, null])
  })

  it('knows February 2027 has 28 days', () => {
    const days = weeksOf('2027-02').flat().filter(Boolean)

    expect(days).toHaveLength(28)
    expect(days.at(-1)).toBe('2027-02-28')
  })

  it('names the day in Portuguese', () => {
    expect(dayTitle('2027-01-15')).toBe('Sexta, 15 de janeiro')
    expect(dayTitle('2026-12-09')).toBe('Quarta, 9 de dezembro')
  })
})
