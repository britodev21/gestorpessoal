import type { Account } from '../../services/types'

/** Contas de exemplo para os testes. O saldo inicial é uma movimentação (t0 e t5 em transactionFixtures). */
export const nubank: Account = {
  id: 'a1', name: 'Nubank', type: 'BANK', balance: '2000.00', active: true,
  openingBalance: { transactionId: 't0', amount: '2000.00', date: '2026-12-01' },
}

export const carteira: Account = {
  id: 'a2', name: 'Carteira', type: 'CASH', balance: '-150.50', active: true,
  openingBalance: { transactionId: 't5', amount: '-150.50', date: '2026-12-01' },
}

/** Arquivada e sem saldo inicial. */
export const bancoAntigo: Account = {
  id: 'a3', name: 'Banco antigo', type: 'BANK', balance: '0.00', active: false, openingBalance: null,
}

/** A data de hoje em Campo Grande (fuso padrão dos espaços), no formato da API (aaaa-mm-dd). */
export function todayInCampoGrande(): string {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'America/Campo_Grande', year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(new Date())
  const part = (type: string) => parts.find((p) => p.type === type)?.value
  return `${part('year')}-${part('month')}-${part('day')}`
}
