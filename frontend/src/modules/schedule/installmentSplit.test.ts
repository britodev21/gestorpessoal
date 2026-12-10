import { describe, expect, it } from 'vitest'
import { splitInstallments } from './installmentSplit'

/** Os mesmos casos de InstallmentSplitTest (backend): a prévia mostra o que o servidor grava (§12 item 69). */
describe('splitInstallments', () => {
  it('pelo total, os centavos vão para a 1ª parcela', () => {
    expect(splitInstallments('total', '1000.00', 3, '2027-01-31')).toEqual({
      total: '1000.00',
      parts: [
        { number: 1, amount: '333.34', dueDate: '2027-01-31' },
        { number: 2, amount: '333.33', dueDate: '2027-02-28' },
        { number: 3, amount: '333.33', dueDate: '2027-03-31' },
      ],
    })
  })

  it('pela parcela, o total é parcela × N', () => {
    const split = splitInstallments('installment', '150.00', 4, '2027-01-31')
    expect(split?.total).toBe('600.00')
    expect(split?.parts.map((part) => part.amount)).toEqual(['150.00', '150.00', '150.00', '150.00'])
  })

  it('uma parcela é o total', () => {
    expect(splitInstallments('total', '99.99', 1, '2027-01-31')?.parts)
      .toEqual([{ number: 1, amount: '99.99', dueDate: '2027-01-31' }])
  })

  it('parcela abaixo de 1 centavo não divide', () => {
    expect(splitInstallments('total', '0.02', 3, '2027-01-31')).toBeNull()
    expect(splitInstallments('total', '0.03', 3, '2027-01-31')?.parts.map((part) => part.amount))
      .toEqual(['0.01', '0.01', '0.01'])
  })

  it('sem número de parcelas válido não divide', () => {
    expect(splitInstallments('total', '100.00', 0, '2027-01-31')).toBeNull()
    expect(splitInstallments('total', '100.00', 481, '2027-01-31')).toBeNull()
  })
})
