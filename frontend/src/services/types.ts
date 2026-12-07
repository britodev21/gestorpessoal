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

/** Valores monetários como string decimal ("1234.56"), como a API envia. */
export interface Account {
  id: string
  name: string
  type: AccountType
  initialBalance: string
  initialBalanceDate: string
  balance: string
  active: boolean
}

export interface AccountInput {
  name: string
  type: AccountType
  initialBalance: string
  initialBalanceDate?: string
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
