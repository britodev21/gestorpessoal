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

/** A data de hoje no fuso do navegador, no formato da API (aaaa-mm-dd). */
export function localToday(): string {
  const now = new Date()
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`
}
