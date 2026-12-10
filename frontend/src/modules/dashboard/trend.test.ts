import { describe, expect, it } from 'vitest'
import { trend } from './trend'

describe('trend', () => {
  it('rounds the change against the previous month', () => {
    expect(trend('1080.00', '1000.00', '2026-11')).toEqual({ direction: 'up', percent: 8, label: '↑ 8% vs nov' })
    expect(trend('580.00', '4010.00', '2026-12')).toEqual({ direction: 'down', percent: 86, label: '↓ 86% vs dez' })
  })

  it('says when nothing changed', () => {
    expect(trend('500.00', '500.00', '2026-12')).toEqual({ direction: 'same', percent: 0, label: '= 0% vs dez' })
  })

  it('has nothing to compare when the previous month is zero or missing', () => {
    expect(trend('500.00', '0.00', '2026-12')).toBeNull()
    expect(trend('500.00', undefined, undefined)).toBeNull()
  })
})
