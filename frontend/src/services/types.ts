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

/** CREDIT_CARD é a conta de um cartão de crédito (RN-90): criada e editada pelo cartão. */
export type AccountType = 'BANK' | 'WALLET' | 'CASH' | 'CREDIT_CARD'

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
export type TransactionType = 'INCOME' | 'EXPENSE' | 'TRANSFER' | 'OPENING_BALANCE' | 'REFUND' | 'LOAN_DISBURSEMENT'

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
  /** Compra no cartão: em quantas parcelas, de que cartão e em que faturas ("aaaa-mm"); nulos e vazia fora dela. */
  installmentCount: number | null
  creditCardId: string | null
  invoices: string[]
  /** Veio de um extrato: valor, data, tipo e contas não mudam (RN-59). */
  imported?: boolean
  /** No estorno, a compra que ele devolve (RN-110). */
  refundedTransactionId?: string | null
  /** Na compra no cartão, quanto já foi estornado (RN-111); nulo fora dela. */
  refundedAmount?: string | null
}

/** Estorno de uma compra no cartão (RN-110): data e descrição opcionais. */
export interface RefundInput {
  amount: string
  date: string | null
  description: string | null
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
  /** Só na compra no cartão (1 a 48); omitido nas outras. */
  installmentCount?: number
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

/** De onde veio o lançamento previsto (fase 4) ou a fatura de cartão (fase 5). */
export type EntrySourceType = 'MANUAL' | 'RECURRENCE' | 'INSTALLMENT' | 'INVOICE'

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
  /** A fatura e o cartão dela (INVOICE). */
  invoiceId: string | null
  creditCardId: string | null
  description: string
  amount: string
  paidAmount: string
  remainingAmount: string
  issueDate: string | null
  dueDate: string
  /** Nula só na fatura de cartão. */
  categoryId: string | null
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
  /** Último vencimento da lista, inclusive (aaaa-mm-dd); sem ele, sem limite (§10.20). */
  to?: string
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
/** Quais colunas (a partir de 0) têm a data, a descrição e o valor, ou débito e crédito (§10.9). */
export interface ColumnMapping {
  hasHeader: boolean
  dateColumn: number | null
  descriptionColumn: number | null
  amountColumn: number | null
  debitColumn: number | null
  creditColumn: number | null
  /** Na coluna única com sinal, o gasto vem positivo (fatura de cartão); senão, negativo (extrato da conta). */
  positiveIsOut: boolean
}

export type ImportBatchStatus = 'PROCESSING' | 'READY' | 'CONFIRMED' | 'CANCELED' | 'FAILED'
export type ImportRowStatus = 'PENDING' | 'VALID' | 'INVALID' | 'DUPLICATE' | 'IGNORED' | 'IMPORTED'
export type ImportRowType = 'INCOME' | 'EXPENSE' | 'TRANSFER' | 'SETTLEMENT'

/** Uma linha do extrato na revisão (RN-52 a RN-57). */
export interface ImportRow {
  id: string
  rowNumber: number
  raw: string[]
  date: string | null
  description: string | null
  amount: string | null
  direction: 'IN' | 'OUT' | null
  rowType: ImportRowType | null
  categoryId: string | null
  counterpartAccountId: string | null
  scheduledEntryId: string | null
  status: ImportRowStatus
  possibleDuplicate: boolean
  errors: string[]
  transactionId: string | null
}

/** Um extrato enviado; na lista, `sample` e `rows` vêm vazias. */
export interface ImportBatch {
  id: string
  accountId: string
  accountName: string | null
  fileName: string
  fileType: 'CSV' | 'XLSX'
  status: ImportBatchStatus
  createdAt: string
  confirmedAt: string | null
  totalRows: number
  validRows: number
  invalidRows: number
  duplicateRows: number
  ignoredRows: number
  importedRows: number
  columnCount: number
  mapping: ColumnMapping
  sample: string[][]
  rows: ImportRow[]
}

/** Ajuste de uma linha: campos ausentes ficam como estão (RN-56). */
export interface ImportRowInput {
  rowType?: ImportRowType
  categoryId?: string | null
  counterpartAccountId?: string | null
  scheduledEntryId?: string | null
  description?: string
  ignored?: boolean
  applyToSimilar?: boolean
}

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

/** Bandeira do cartão (docs/database.md §3.8). */
export type CardBrand = 'VISA' | 'MASTERCARD' | 'ELO' | 'AMEX' | 'HIPERCARD' | 'OTHER'

/** Situação da fatura, calculada pelo servidor com o "hoje" do espaço (RN-99). */
export type InvoiceStatus = 'OPEN' | 'CLOSED' | 'PARTIALLY_PAID' | 'PAID' | 'OVERDUE'

/** Item da fatura: a compra à vista ou uma parcela dela, com os dados atuais da compra. */
/** Tipo do item da fatura (§10.12): compra ou parcela, estorno, encargo e saldo levado de/para outra fatura. */
export type InvoiceItemKind = 'PURCHASE' | 'REFUND' | 'CHARGE' | 'CARRYOVER'

export interface InvoiceItem {
  /** Nulo no saldo levado, que não é movimentação. */
  transactionId: string | null
  kind: InvoiceItemKind
  date: string
  description: string
  categoryId: string | null
  installmentNumber: number | null
  installmentCount: number | null
  amount: string
  canceled: boolean
}

/** Quanto cada categoria soma na fatura, com estornos descontados. */
export interface InvoiceCategoryTotal {
  categoryId: string
  amount: string
}

/** Fatura de um mês ("aaaa-mm"); entryId é o lançamento a pagar dela, nulo enquanto a fatura não existe. */
export interface Invoice {
  month: string
  closingDate: string
  dueDate: string
  totalAmount: string
  paidAmount: string
  remainingAmount: string
  /** Crédito da fatura, quando os estornos passam das compras (RN-112). */
  credit: string
  status: InvoiceStatus
  entryId: string | null
  /** Só na fatura de um mês. */
  items: InvoiceItem[] | null
  byCategory?: InvoiceCategoryTotal[] | null
}

/** Encargo numa fatura (RN-114). */
export interface ChargeInput {
  description: string
  amount: string
  categoryId: string
  date: string | null
}

/** Levar o saldo para a fatura seguinte (RN-115, RN-116). */
export interface CarryOverInput {
  interest: string | null
  iof: string | null
}

/** Cartão de crédito: o nome e a situação são os da conta dele (RN-90); disponível = limite + saldo (RN-91). */
export interface CreditCard {
  id: string
  accountId: string
  name: string
  brand: CardBrand
  creditLimit: string
  available: string
  closingDay: number
  dueDay: number
  active: boolean
  currentInvoice: Invoice
  /** Só no GET de um cartão, do mês mais novo ao mais antigo. */
  invoices: Invoice[] | null
}

export interface CreditCardInput {
  name: string
  brand: CardBrand
  creditLimit: string
  closingDay: number
  dueDay: number
}

/** Quantos lançamentos e quanto falta deles. */
export interface DashboardCount {
  count: number
  amount: string
}

/** Restante a pagar e a receber num período. */
export interface DashboardSplit {
  payable: string
  receivable: string
}

/** Os números da visão geral do mês atual (docs/architecture.md §10.7, RN-40, RN-42). */
export interface Dashboard {
  month: string
  today: string
  /** Saldo das contas ativas que não são cartão. */
  balance: string
  openInvoices: string
  income: string
  expense: string
  overdue: { payable: DashboardCount; receivable: DashboardCount }
  next7: DashboardSplit
  next30: DashboardSplit
  projectedDate: string
  projectedBalance: string
  expensesByCategory: { categoryId: string; amount: string }[]
  monthlyFlow: { month: string; income: string; expense: string }[]
  upcoming: ScheduledEntry[]
}

/** O período do Resumo (§10.21); a semana vai de segunda a domingo. */
export type SummaryPeriod = 'DAY' | 'WEEK' | 'MONTH'

/** O Resumo de um período (§10.21): os mesmos números da visão geral, dia a dia e por categoria. */
export interface Summary {
  period: SummaryPeriod
  from: string
  to: string
  today: string
  income: string
  expense: string
  result: string
  /** O período anterior inteiro, com o que a variação compara (decisão 155). */
  previous: { from: string; to: string; income: string; expense: string }
  /** Todos os dias de {@code from} a {@code to}, com zero nos dias sem movimentação. */
  days: { date: string; income: string; expense: string }[]
  /** Despesas por categoria, da maior para a menor. */
  categories: { categoryId: string; amount: string }[]
}

/** A agenda de um mês (RN-41) com o saldo previsto no fim de cada dia, de hoje em diante (RN-42). */
export interface Agenda {
  month: string
  today: string
  entries: ScheduledEntry[]
  projection: { date: string; balance: string }[]
}

/** Sistema do cronograma do empréstimo (RN-103): parcela fixa, amortização fixa ou parcela informada. */
export type LoanSystem = 'PRICE' | 'SAC' | 'FIXED'

/** Situação do contrato; quitado é calculado pelas parcelas (RN-105). */
export type LoanStatus = 'ACTIVE' | 'PAID_OFF' | 'CANCELED'

/** Uma parcela do empréstimo: juros e amortização nulos na parcela informada. */
export interface LoanInstallment {
  number: number
  dueDate: string
  amount: string
  principal: string | null
  interest: string | null
  entryId: string | null
  status: EntryStatus
}

/** Contrato de empréstimo ou financiamento (§10.13); o cronograma só vem no detalhe. */
export interface Loan {
  id: string
  name: string
  lender: string | null
  principal: string
  system: LoanSystem
  /** Taxa mensal em fração ("0.014900" = 1,49% a.m.); nula na parcela informada. */
  interestRate: string | null
  installmentAmount: string | null
  installmentCount: number
  startDate: string
  firstDueDate: string
  categoryId: string
  accountId: string | null
  notes: string | null
  status: LoanStatus
  balance: string
  totalAmount: string
  totalInterest: string
  paidAmount: string
  paidCount: number
  nextDueDate: string | null
  nextAmount: string | null
  cancelReason: string | null
  installments: LoanInstallment[] | null
}

/** O cronograma sem gravar (decisão 128). */
export interface LoanPreview {
  totalAmount: string
  totalInterest: string
  installments: LoanInstallment[]
}

export interface LoanInput {
  name: string
  lender: string | null
  principal: string
  system: LoanSystem
  interestRate: string | null
  installmentAmount: string | null
  installmentCount: number
  startDate: string
  firstDueDate: string
  categoryId: string
  accountId: string | null
  notes: string | null
}

/** Uma pessoa do espaço (docs/architecture.md §10.14); {@code you} marca quem está logado. */
export interface SharingPerson {
  id: string
  userId: string
  name: string
  email: string
  role: TenantRole
  you: boolean
}

export interface SharingInvitation {
  id: string
  email: string
  role: TenantRole
  expiresAt: string
  expired: boolean
}

export interface SharingMembers {
  yourRole: TenantRole
  people: SharingPerson[]
  /** Só para dono e administradores. */
  pending: SharingInvitation[]
}

export interface InvitationPreview {
  tenantName: string
  inviterName: string
  role: TenantRole
  email: string
  expiresAt: string
  forYou: boolean
}

export type NotificationType = 'DUE_SOON' | 'DUE_TODAY' | 'OVERDUE' | 'INVOICE_DUE' | 'INVOICE_SUMMARY' | 'SPENDING_LIMIT'

/** Um aviso (docs/architecture.md §10.15); {@code link} é uma rota do app. */
export interface AppNotification {
  id: string
  type: NotificationType
  title: string
  body: string | null
  link: string | null
  read: boolean
  createdAt: string
}

export interface NotificationInbox {
  unreadCount: number
  items: AppNotification[]
}

export interface NotificationPreferences {
  dueEnabled: boolean
  dueDaysBefore: number
  invoiceSummaryEnabled: boolean
  invoiceSummaryEveryDays: number
  spendingEnabled: boolean
  emailEnabled: boolean
}

/** Limite de gasto do mês; {@code categoryId} nulo é o total do mês. */
export interface SpendingLimit {
  id: string
  categoryId: string | null
  categoryName: string | null
  amount: string
  spent: string
  percent: number
}

export type SubscriptionStatus = 'TRIALING' | 'COURTESY' | 'ACTIVE' | 'PAST_DUE' | 'CANCELED' | 'FREE'

/** O plano do espaço ativo (docs/architecture.md §10.16). */
export interface SubscriptionView {
  plan: 'FREE' | 'PRO'
  status: SubscriptionStatus
  trialEndsAt: string | null
  currentPeriodEnd: string | null
  price: string
  paymentAvailable: boolean
  owner: boolean
}
