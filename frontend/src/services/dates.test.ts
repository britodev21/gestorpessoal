import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { todayIn } from './dates'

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
})
