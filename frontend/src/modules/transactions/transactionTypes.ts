import type { PaymentMethod, TransactionType } from '../../services/types'

export const TRANSACTION_TYPE_LABELS: Record<TransactionType, string> = {
  EXPENSE: 'Despesa',
  INCOME: 'Receita',
  TRANSFER: 'Transferência',
  OPENING_BALANCE: 'Saldo inicial',
  REFUND: 'Estorno',
  LOAN_DISBURSEMENT: 'Empréstimo recebido',
}

/**
 * Tipos que se escolhem no formulário, na ordem da tela (despesa é o padrão). O saldo inicial tem
 * formulário próprio, aberto pela conta (RN-03).
 */
export const TRANSACTION_TYPES: TransactionType[] = ['EXPENSE', 'INCOME', 'TRANSFER']

/** Tipos do filtro da lista: os do formulário e o saldo inicial. */
export const FILTER_TYPES: TransactionType[] = [...TRANSACTION_TYPES, 'OPENING_BALANCE']

/** Formulário do saldo inicial de uma conta. */
export function openingBalancePath(accountId: string) {
  return `/movimentacoes/nova?tipo=OPENING_BALANCE&conta=${accountId}`
}

export const PAYMENT_METHOD_LABELS: Record<PaymentMethod, string> = {
  PIX: 'Pix',
  BOLETO: 'Boleto',
  DEBIT_CARD: 'Cartão de débito',
  CREDIT_CARD: 'Cartão de crédito',
  CASH: 'Dinheiro',
  BANK_TRANSFER: 'Transferência bancária',
  AUTO_DEBIT: 'Débito automático',
  OTHER: 'Outro',
}

/**
 * Meios oferecidos no formulário. "Cartão de crédito" só entra na fase 5: antes disso, o gasto no
 * cartão lançado na conta bancária seria contado de novo ao pagar a fatura (architecture.md §10.3).
 */
export const PAYMENT_METHOD_OPTIONS: PaymentMethod[] = [
  'PIX', 'BOLETO', 'DEBIT_CARD', 'CASH', 'BANK_TRANSFER', 'AUTO_DEBIT', 'OTHER',
]

/** O tipo vindo da URL (?tipo=), ou null se não for um tipo conhecido. */
export function transactionTypeFromQuery(value: string | null): TransactionType | null {
  return value !== null && (FILTER_TYPES as string[]).includes(value) ? (value as TransactionType) : null
}
