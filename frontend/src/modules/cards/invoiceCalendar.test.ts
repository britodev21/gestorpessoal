import { describe, expect, it } from 'vitest'
import { closingDate, dueDate, firstMonth, purchaseMonths } from './invoiceCalendar'
import { nubankCard } from './cardFixtures'

/** Os mesmos casos de InvoiceCalendarTest (backend): a dica da tela tem de concordar com o servidor (RN-92, RN-93). */
const computed = (closingDay: number, dueDay: number) => (month: string) => closingDate(month, closingDay, dueDay)

describe('invoiceCalendar', () => {
  it('closes in the same month when closing comes before due', () => {
    expect(closingDate('2027-03', 3, 10)).toBe('2027-03-03')
    expect(dueDate('2027-03', 10)).toBe('2027-03-10')
  })

  it('closes in the previous month otherwise', () => {
    expect(closingDate('2027-03', 28, 5)).toBe('2027-02-28')
    expect(dueDate('2027-03', 5)).toBe('2027-03-05')
    expect(closingDate('2027-03', 10, 10)).toBe('2027-02-10')
  })

  it('uses the last day when the month has no such day', () => {
    expect(closingDate('2027-02', 31, 10)).toBe('2027-01-31')
    expect(closingDate('2027-03', 31, 10)).toBe('2027-02-28')
    expect(closingDate('2027-02', 30, 31)).toBe('2027-02-28')
    expect(dueDate('2027-02', 31)).toBe('2027-02-28')
    expect(dueDate('2028-02', 30)).toBe('2028-02-29')
  })

  it('sends a purchase on the closing day to the next invoice', () => {
    expect(firstMonth('2027-03-03', computed(3, 10))).toBe('2027-04')
    expect(firstMonth('2027-03-02', computed(3, 10))).toBe('2027-03')
    expect(firstMonth('2027-01-15', computed(3, 10))).toBe('2027-02')
  })

  it('handles closing after due', () => {
    expect(firstMonth('2027-02-28', computed(28, 5))).toBe('2027-04')
    expect(firstMonth('2027-02-27', computed(28, 5))).toBe('2027-03')
    expect(firstMonth('2027-12-31', computed(31, 10))).toBe('2028-02')
  })

  it('uses the stored closing date when given', () => {
    const closingOf = (month: string) => (month === '2027-02' ? '2027-02-03' : closingDate(month, 10, 17))
    expect(firstMonth('2027-02-05', closingOf)).toBe('2027-03')
    expect(firstMonth('2027-01-25', closingOf)).toBe('2027-02')
  })

  it('lists the months of an installment purchase, trusting the current invoice dates', () => {
    expect(purchaseMonths(nubankCard, '2027-01-15', 3)).toEqual(['2027-02', '2027-03', '2027-04'])
    // a fatura atual já existe e fecha em 05/02, não em 03/02
    const card = { ...nubankCard, currentInvoice: { ...nubankCard.currentInvoice, closingDate: '2027-02-05' } }
    expect(purchaseMonths(card, '2027-02-04', 1)).toEqual(['2027-02'])
    expect(purchaseMonths(nubankCard, '2027-02-04', 1)).toEqual(['2027-03'])
  })
})
