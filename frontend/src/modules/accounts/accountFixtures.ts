import type { Account } from '../../services/types'

/** Contas de exemplo para os testes. */
export const nubank: Account = {
  id: 'a1', name: 'Nubank', type: 'BANK', initialBalance: '2000.00', initialBalanceDate: '2026-12-01',
  balance: '2000.00', active: true,
}

export const carteira: Account = {
  id: 'a2', name: 'Carteira', type: 'CASH', initialBalance: '-150.50', initialBalanceDate: '2026-12-01',
  balance: '-150.50', active: true,
}

export const bancoAntigo: Account = {
  id: 'a3', name: 'Banco antigo', type: 'BANK', initialBalance: '0.00', initialBalanceDate: '2026-11-01',
  balance: '0.00', active: false,
}

/** A data de hoje em Campo Grande (fuso padrão dos espaços), no formato da API (aaaa-mm-dd). */
export function todayInCampoGrande(): string {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'America/Campo_Grande', year: 'numeric', month: '2-digit', day: '2-digit',
  }).formatToParts(new Date())
  const part = (type: string) => parts.find((p) => p.type === type)?.value
  return `${part('year')}-${part('month')}-${part('day')}`
}
