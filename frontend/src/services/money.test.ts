import { describe, expect, it } from 'vitest'
import { formatMoney, formatMoneyInput, parseMoneyInput, sumMoney } from './money'

describe('parseMoneyInput', () => {
  it.each([
    ['1.234,56', '1234.56'],
    ['1234,5', '1234.50'],
    ['-50', '-50.00'],
    ['R$ 10', '10.00'],
    ['1.234', '1234.00'],
    ['10.5', '10.50'],
    ['0', '0.00'],
    ['  2.000,00  ', '2000.00'],
    ['-R$ 1.000,10', '-1000.10'],
    ['10.555', '10555.00'],
    ['-0', '0.00'],
  ])('reads %j as %s', (text, expected) => {
    expect(parseMoneyInput(text)).toBe(expected)
  })

  it.each(['1,2,3', 'abc', '', '   ', '12345678901234', '1,234', '1.23.4', '-'])('rejects %j', (text) => {
    expect(parseMoneyInput(text)).toBeNull()
  })
})

describe('formatMoney', () => {
  it('formats as Brazilian reais', () => {
    expect(formatMoney('-1234.5')).toMatch(/^-R\$\s1\.234,50$/)
    expect(formatMoney('2000.00')).toMatch(/^R\$\s2\.000,00$/)
  })
})

describe('formatMoneyInput', () => {
  it('formats a decimal string for editing, without the currency symbol', () => {
    expect(formatMoneyInput('1234.5')).toBe('1.234,50')
    expect(formatMoneyInput('-0.10')).toBe('-0,10')
  })
})

describe('sumMoney', () => {
  it('adds decimal strings without floating point errors', () => {
    expect(sumMoney(['0.10', '0.20', '-1.00'])).toBe('-0.70')
    expect(sumMoney(['9999999999999.99', '0.01'])).toBe('10000000000000.00')
    expect(sumMoney([])).toBe('0.00')
  })
})
