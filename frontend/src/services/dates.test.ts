import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  addDays, addMonths, addYears, currentMonthIn, formatDate, formatInstantDate, formatMonth, monthRange, shiftMonth,
  todayIn,
} from './dates'

describe('todayIn', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    // 23:30 de 06/12 em Campo Grande (UTC-4); 00:30 de 07/12 em São Paulo (UTC-3).
    vi.setSystemTime(new Date('2026-12-07T03:30:00Z'))
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('usa Campo Grande por padrão', () => {
    expect(todayIn()).toBe('2026-12-06')
  })

  it('usa o fuso informado', () => {
    expect(todayIn('America/Sao_Paulo')).toBe('2026-12-07')
  })

  it('currentMonthIn segue o dia no fuso', () => {
    vi.setSystemTime(new Date('2026-12-01T03:30:00Z'))
    expect(currentMonthIn()).toBe('2026-11')
    expect(currentMonthIn('America/Sao_Paulo')).toBe('2026-12')
  })
})

describe('meses e datas', () => {
  it('monthRange vai do primeiro ao último dia', () => {
    expect(monthRange('2026-02')).toEqual({ from: '2026-02-01', to: '2026-02-28' })
    expect(monthRange('2024-02')).toEqual({ from: '2024-02-01', to: '2024-02-29' })
    expect(monthRange('2026-12')).toEqual({ from: '2026-12-01', to: '2026-12-31' })
  })

  it('shiftMonth atravessa o ano', () => {
    expect(shiftMonth('2026-01', -1)).toBe('2025-12')
    expect(shiftMonth('2026-12', 1)).toBe('2027-01')
    expect(shiftMonth('2026-05', 0)).toBe('2026-05')
  })

  it('formatMonth escreve o mês por extenso', () => {
    expect(formatMonth('2026-12')).toBe('dezembro de 2026')
    expect(formatMonth('2027-01')).toBe('janeiro de 2027')
  })

  it('formatDate usa dd/MM/aaaa sem depender do fuso', () => {
    expect(formatDate('2026-12-07')).toBe('07/12/2026')
    expect(formatDate('2026-01-01')).toBe('01/01/2026')
  })

  it('formatInstantDate mostra o dia do instante no fuso do espaço', () => {
    expect(formatInstantDate('2026-12-02T03:30:00Z')).toBe('01/12/2026')
    expect(formatInstantDate('2026-12-02T03:30:00Z', 'America/Sao_Paulo')).toBe('02/12/2026')
  })
})

describe('addDays, addMonths e addYears', () => {
  it('somam dias atravessando o mês e o ano', () => {
    expect(addDays('2026-12-30', 3)).toBe('2027-01-02')
    expect(addDays('2027-03-01', -1)).toBe('2027-02-28')
  })

  it('usam o último dia do mês quando o dia não existe (RN-21)', () => {
    expect(addMonths('2027-01-31', 1)).toBe('2027-02-28')
    expect(addMonths('2027-01-31', 3)).toBe('2027-04-30')
    expect(addMonths('2028-01-31', 1)).toBe('2028-02-29')
    expect(addMonths('2026-11-15', 2)).toBe('2027-01-15')
  })

  it('29/02 vira 28/02 em ano não bissexto', () => {
    expect(addYears('2028-02-29', 1)).toBe('2029-02-28')
    expect(addYears('2028-02-29', 4)).toBe('2032-02-29')
  })
})
