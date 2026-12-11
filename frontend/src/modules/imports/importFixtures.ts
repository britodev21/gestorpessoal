import type { ImportBatch, ImportRow } from '../../services/types'

/** O extrato de dezembro do Nubank (a1) logo depois do envio: colunas sugeridas e as primeiras linhas. */
export const uploadedBatch: ImportBatch = {
  id: 'b1',
  accountId: 'a1',
  accountName: 'Nubank',
  fileName: 'extrato dezembro.csv',
  fileType: 'CSV',
  status: 'PROCESSING',
  createdAt: '2026-12-10T15:00:00Z',
  confirmedAt: null,
  totalRows: 4,
  validRows: 0,
  invalidRows: 0,
  duplicateRows: 0,
  ignoredRows: 0,
  importedRows: 0,
  columnCount: 3,
  mapping: {
    hasHeader: true, dateColumn: 0, descriptionColumn: 1, amountColumn: 2, debitColumn: null, creditColumn: null,
    positiveIsOut: false,
  },
  sample: [
    ['Data', 'Histórico', 'Valor'],
    ['08/12/2026', 'Mercado Bom Preço', '-312,45'],
    ['05/12/2026', 'Salário', '5.200,00'],
    ['32/12/2026', 'Data errada', '10,00'],
  ],
  rows: [],
}

/** Uma fatura de cartão: a compra vem positiva, e o estorno e o pagamento, negativos (decisão 164). */
export const uploadedCardBatch: ImportBatch = {
  ...uploadedBatch,
  fileName: 'fatura dezembro.csv',
  mapping: { ...uploadedBatch.mapping, positiveIsOut: true },
  sample: [
    ['Data', 'Histórico', 'Valor'],
    ['08/12/2026', 'Mercado Bom Preço', '312,45'],
    ['09/12/2026', 'Estorno Loja X', '-20,00'],
    ['07/12/2026', 'Pagamento recebido', '-500,00'],
  ],
}

const row = (overrides: Partial<ImportRow>): ImportRow => ({
  id: 'r0', rowNumber: 2, raw: [], date: '2026-12-08', description: 'Mercado', amount: '10.00', direction: 'OUT',
  rowType: 'EXPENSE', categoryId: 'c1', counterpartAccountId: null, scheduledEntryId: null, status: 'VALID',
  possibleDuplicate: false, errors: [], transactionId: null, ...overrides,
})

export const marketRow = row({ id: 'r1', rowNumber: 2, description: 'Mercado Bom Preço', amount: '312.45' })
export const salaryRow = row({
  id: 'r2', rowNumber: 3, description: 'Salário', amount: '5200.00', direction: 'IN', rowType: 'SETTLEMENT',
  categoryId: null, scheduledEntryId: 'e5', date: '2026-12-05',
})
export const duplicateRow = row({
  id: 'r3', rowNumber: 4, description: 'Padaria', amount: '7.00', status: 'IGNORED', possibleDuplicate: true,
})
export const alreadyRow = row({ id: 'r4', rowNumber: 5, description: 'Café', amount: '5.00', status: 'DUPLICATE' })
export const invalidRow = row({
  id: 'r5', rowNumber: 6, date: null, description: 'Data errada', amount: '10.00', status: 'INVALID',
  rowType: null, categoryId: null, raw: ['32/12/2026', 'Data errada', '10,00'], errors: ['Data inválida: "32/12/2026".'],
})

/** O mesmo extrato pronto para a revisão. */
export const readyBatch: ImportBatch = {
  ...uploadedBatch,
  status: 'READY',
  totalRows: 5,
  validRows: 2,
  invalidRows: 1,
  duplicateRows: 1,
  ignoredRows: 1,
  rows: [marketRow, salaryRow, duplicateRow, alreadyRow, invalidRow],
}
