import type { AccountType } from '../../services/types'

export const ACCOUNT_TYPES: readonly { type: AccountType; label: string }[] = [
  { type: 'BANK', label: 'Conta bancária' },
  { type: 'WALLET', label: 'Carteira digital' },
  { type: 'CASH', label: 'Dinheiro' },
]

export function accountTypeLabel(type: AccountType): string {
  if (type === 'CREDIT_CARD') return 'Cartão de crédito'
  return ACCOUNT_TYPES.find((option) => option.type === type)?.label ?? type
}
