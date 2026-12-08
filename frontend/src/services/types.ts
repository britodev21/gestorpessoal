export interface UserView {
  id: string
  name: string
  email: string
}

export interface AuthResponse {
  accessToken: string
  tokenType: 'Bearer'
  expiresIn: number
  user: UserView
}

export type TenantRole = 'OWNER' | 'ADMIN' | 'MEMBER'

export interface TenantMembership {
  tenantId: string
  name: string
  role: TenantRole
  /** Fuso do espaço (IANA); define o "hoje" (RN-80). */
  timezone: string
}

export type AccountType = 'BANK' | 'WALLET' | 'CASH'

/** Saldo inicial da conta: uma movimentação do tipo OPENING_BALANCE (RN-03). */
export interface OpeningBalance {
  transactionId: string
  amount: string
  date: string
}

/** Valores monetários como string decimal ("1234.56"), como a API envia. */
export interface Account {
  id: string
  name: string
  type: AccountType
  balance: string
  active: boolean
  /** Nulo enquanto a conta não tem saldo inicial. */
  openingBalance: OpeningBalance | null
}

export interface AccountInput {
  name: string
  type: AccountType
}

export type CategoryType = 'INCOME' | 'EXPENSE'

export interface Category {
  id: string
  name: string
  type: CategoryType
  color: string
  icon: string
  active: boolean
}

export interface CategoryInput {
  name: string
  type: CategoryType
  color: string
  icon: string
}

/** OPENING_BALANCE é o saldo inicial da conta: não é receita nem despesa, e o valor pode ser zero ou negativo. */
export type TransactionType = 'INCOME' | 'EXPENSE' | 'TRANSFER' | 'OPENING_BALANCE'

export type TransactionStatus = 'POSTED' | 'CANCELED'

export type PaymentMethod =
  | 'PIX' | 'BOLETO' | 'DEBIT_CARD' | 'CREDIT_CARD' | 'CASH' | 'BANK_TRANSFER' | 'AUTO_DEBIT' | 'OTHER'

/** Movimentação como a API devolve; valor em string decimal, conta e categoria só pelo id. */
export interface Transaction {
  id: string
  type: TransactionType
  status: TransactionStatus
  accountId: string
  destinationAccountId: string | null
  categoryId: string | null
  amount: string
  date: string
  description: string
  paymentMethod: PaymentMethod | null
  notes: string | null
  canceledAt: string | null
  cancelReason: string | null
  /** O que uma quitação quitou; vazia quando não é quitação (RN-15). */
  allocations: Allocation[]
}

/** Quanto de uma quitação foi para um lançamento previsto, com a descrição e a categoria dele. */
export interface Allocation {
  scheduledEntryId: string
  description: string
  categoryId: string | null
  amount: string
  interestAmount: string
  discountAmount: string
}

export interface TransactionInput {
  type: TransactionType
  accountId: string
  destinationAccountId: string | null
  categoryId: string | null
  amount: string
  date?: string
  description: string
  paymentMethod: PaymentMethod | null
  notes: string | null
}

/** Filtros da lista; todos opcionais. */
export interface TransactionFilters {
  from?: string
  to?: string
  accountId?: string
  categoryId?: string
  type?: TransactionType
  includeCanceled?: boolean
  page?: number
  size?: number
}

export interface TransactionPage {
  items: Transaction[]
  page: number
  size: number
  totalItems: number
  totalPages: number
  /** Receitas e despesas não canceladas de todas as páginas do filtro. */
  totals: { income: string; expense: string }
}

/** A pagar (OUT) ou a receber (IN); nunca muda. */
export type EntryDirection = 'OUT' | 'IN'

/** Situação efetiva do lançamento previsto: OVERDUE é calculado, não gravado (RN-12). */
export type EntryStatus = 'PENDING' | 'PARTIALLY_PAID' | 'PAID' | 'CANCELED' | 'OVERDUE'

/** Filtro de situação da lista: em aberto inclui os atrasados. */
export type EntrySituation = 'OPEN' | 'OVERDUE' | 'PAID' | 'CANCELED'

/** Uma quitação vista do lançamento: o que ela quitou dele e se foi cancelada. */
export interface EntrySettlement {
  transactionId: string
  date: string
  accountId: string
  amount: string
  interestAmount: string
  discountAmount: string
  status: TransactionStatus
}

/** De onde veio o lançamento previsto (fase 4). */
export type EntrySourceType = 'MANUAL' | 'RECURRENCE' | 'INSTALLMENT'

export interface ScheduledEntry {
  id: string
  direction: EntryDirection
  status: EntryStatus
  sourceType: EntrySourceType
  /** A regra que o gerou (RECURRENCE). */
  recurrenceRuleId: string | null
  /** O parcelamento e o número da parcela (INSTALLMENT). */
  installmentPlanId: string | null
  installmentNumber: number | null
  description: string
  amount: string
  paidAmount: string
  remainingAmount: string
  issueDate: string | null
  dueDate: string
  categoryId: string
  accountId: string | null
  notes: string | null
  canceledAt: string | null
  cancelReason: string | null
  /** Só no GET de um lançamento. */
  settlements: EntrySettlement[] | null
}

export interface EntryInput {
  direction: EntryDirection
  description: string
  amount: string
  dueDate: string
  issueDate: string | null
  categoryId: string
  accountId: string | null
  notes: string | null
}

export interface EntryFilters {
  direction: EntryDirection
  situation?: EntrySituation
  page?: number
  size?: number
}

export interface EntryPage {
  items: ScheduledEntry[]
  page: number
  size: number
  totalItems: number
  totalPages: number
  /** O que falta dos lançamentos em aberto da direção e, deles, dos atrasados. */
  totals: { open: string; overdue: string }
}

export interface AllocationInput {
  scheduledEntryId: string
  amount: string
  interestAmount: string | null
  discountAmount: string | null
}

export interface SettlementInput {
  accountId: string
  date: string
  description: string
  paymentMethod: PaymentMethod | null
  notes: string | null
  allocations: AllocationInput[]
}

export type RecurrenceFrequency = 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'YEARLY'

/** Regra de recorrência (architecture.md §10.5). */
export interface Recurrence {
  id: string
  direction: EntryDirection
  description: string
  amount: string
  categoryId: string
  accountId: string | null
  frequency: RecurrenceFrequency
  intervalCount: number
  startDate: string
  endDate: string | null
  /** A próxima data ainda não gerada; nula quando a regra terminou. */
  nextOccurrence: string | null
  active: boolean
  /** Os lançamentos gerados, só no GET de uma regra (do vencimento mais distante ao mais antigo). */
  entries: ScheduledEntry[] | null
}

export interface RecurrenceInput {
  direction: EntryDirection
  description: string
  amount: string
  categoryId: string
  accountId: string | null
  frequency: RecurrenceFrequency
  intervalCount: number
  startDate: string
  endDate: string | null
  /** Só na alteração (RN-25, RN-26). */
  applyToPending?: boolean
  cancelPendingAfterEnd?: boolean
}

/** ACTIVE, FINISHED (nenhuma parcela em aberto) ou CANCELED. */
export type PlanStatus = 'ACTIVE' | 'FINISHED' | 'CANCELED'

/** Uma parcela: valor e vencimento contratados, e o lançamento com os vigentes (RN-30). */
export interface Installment {
  number: number
  amount: string
  dueDate: string
  entry: { id: string; amount: string; dueDate: string; status: EntryStatus }
}

export interface InstallmentPlan {
  id: string
  description: string
  totalAmount: string
  installmentCount: number
  firstDueDate: string
  categoryId: string
  accountId: string | null
  status: PlanStatus
  paidCount: number
  nextDueDate: string | null
  cancelReason: string | null
  /** Só no GET de um parcelamento. */
  installments: Installment[] | null
}

/** Exatamente um dos dois valores (RN-31). */
export interface InstallmentPlanInput {
  description: string
  totalAmount: string | null
  installmentAmount: string | null
  installmentCount: number
  firstDueDate: string
  categoryId: string
  accountId: string | null
}

/** Erro da API no formato Problem Details (RFC 9457). */
export class ApiError extends Error {
  readonly status: number
  readonly title: string
  readonly detail?: string
  readonly errors?: Record<string, string>

  constructor(status: number, title: string, detail?: string, errors?: Record<string, string>) {
    super(detail ?? title)
    this.name = 'ApiError'
    this.status = status
    this.title = title
    this.detail = detail
    this.errors = errors
  }
}
