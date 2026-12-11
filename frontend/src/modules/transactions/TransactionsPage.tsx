import { ArrowLeftRight, ChevronLeft, ChevronRight, Flag, SlidersHorizontal } from 'lucide-react'
import { useCallback, useId, useMemo, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { SelectField } from '../../components/SelectField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData } from '../../hooks/useTenantData'
import { createAccountApi } from '../../services/accountApi'
import { createCategoryApi } from '../../services/categoryApi'
import { currentMonthIn, formatDate, formatMonth, isMonth, monthRange, shiftMonth } from '../../services/dates'
import { formatMoney, sumMoney } from '../../services/money'
import { createTransactionApi } from '../../services/transactionApi'
import type { Account, Category, Transaction, TransactionFilters, TransactionPage } from '../../services/types'
import { CategoryIcon } from '../categories/CategoryIcon'
import { FILTER_TYPES, TRANSACTION_TYPE_LABELS, transactionTypeFromQuery } from './transactionTypes'
import styles from './Transactions.module.css'

const PAGE_SIZE = 50

/** Movimentações de um mês, com resumo, filtros na URL e "Carregar mais" (architecture.md §10.3). */
export function TransactionsPage() {
  const { api, activeTenant } = useAuth()
  const transactionApi = useMemo(() => createTransactionApi(api), [api])
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])

  const [searchParams, setSearchParams] = useSearchParams()
  const currentMonth = currentMonthIn(activeTenant?.timezone)
  const monthParam = searchParams.get('mes')
  const month = isMonth(monthParam) ? monthParam : currentMonth
  const accountId = searchParams.get('conta') ?? ''
  const categoryId = searchParams.get('categoria') ?? ''
  const type = transactionTypeFromQuery(searchParams.get('tipo'))
  const includeCanceled = searchParams.get('canceladas') === '1'
  // No celular, os filtros ficam atrás de um botão que conta os ativos (decisão 161); no computador, sempre à vista.
  const [filtersOpen, setFiltersOpen] = useState(false)
  const filtersId = useId()
  const activeFilters = [accountId, categoryId, type, includeCanceled].filter(Boolean).length

  const filters = useMemo<TransactionFilters>(() => ({
    ...monthRange(month),
    accountId: accountId || undefined,
    categoryId: categoryId || undefined,
    type: type ?? undefined,
    includeCanceled: includeCanceled || undefined,
    size: PAGE_SIZE,
  }), [month, accountId, categoryId, type, includeCanceled])

  const loadReferences = useCallback(
    () => Promise.all([accountApi.listAccounts(), categoryApi.listCategories()]),
    [accountApi, categoryApi])
  const { state: references } = useTenantData(loadReferences)
  const loadFirstPage = useCallback(() => transactionApi.listTransactions({ ...filters, page: 0 }), [transactionApi, filters])
  const { state } = useTenantData(loadFirstPage)

  // Páginas seguintes, ligadas aos filtros em que foram carregadas: mudar o filtro recomeça da página 0.
  const [more, setMore] = useState<{ filters: TransactionFilters; pages: TransactionPage[] } | null>(null)
  const extraPages = more && more.filters === filters ? more.pages : []
  const loadingMore = useRef(false)
  const [moreError, setMoreError] = useState<FormError | null>(null)
  const [busy, setBusy] = useState(false)

  function update(changes: Record<string, string | null>) {
    const next = new URLSearchParams(searchParams)
    for (const [name, value] of Object.entries(changes)) {
      if (value) next.set(name, value)
      else next.delete(name)
    }
    setSearchParams(next, { replace: true })
  }

  async function loadMore(last: TransactionPage) {
    if (loadingMore.current) return
    loadingMore.current = true
    setBusy(true)
    setMoreError(null)
    try {
      const next = await transactionApi.listTransactions({ ...filters, page: last.page + 1 })
      setMore({ filters, pages: [...extraPages, next] })
    } catch (error) {
      setMoreError(toFormError(error))
    } finally {
      loadingMore.current = false
      setBusy(false)
    }
  }

  const ready = state.status === 'ready' && references.status === 'ready'
  const [accounts, categories] = references.status === 'ready' ? references.data : [[], []]
  const firstPage = state.status === 'ready' ? state.data : null
  const lastPage = extraPages.at(-1) ?? firstPage
  const items = firstPage ? [...firstPage.items, ...extraPages.flatMap((page) => page.items)] : []
  const error = state.status === 'error' ? state.error : references.status === 'error' ? references.error : null

  return (
    <div className={`${ui.page} ${ui.wide}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Movimentações</h1>
        <div className={ui.actions}>
          <Link to="/movimentacoes/importar" className={ui.secondary}>Importar extrato</Link>
          <Link to="/movimentacoes/nova" className={ui.primary}>Nova movimentação</Link>
        </div>
      </header>

      <div className={ui.split}>
        <div className={ui.aside}>
          <div className={styles.monthNav}>
            <button type="button" aria-label="Mês anterior" onClick={() => update({ mes: shiftMonth(month, -1) })}>
              <ChevronLeft size={20} aria-hidden="true" />
            </button>
            <p className={styles.month} aria-live="polite">{formatMonth(month)}</p>
            <button type="button" aria-label="Próximo mês" disabled={month >= currentMonth}
              onClick={() => update({ mes: shiftMonth(month, 1) })}>
              <ChevronRight size={20} aria-hidden="true" />
            </button>
          </div>

          {firstPage && <Summary totals={firstPage.totals} />}

          <button type="button" className={styles.filtersToggle} aria-expanded={filtersOpen} aria-controls={filtersId}
            onClick={() => setFiltersOpen((open) => !open)}>
            <SlidersHorizontal size={18} aria-hidden="true" />
            Filtros
            {activeFilters > 0 && <span className={styles.filtersCount}>{activeFilters}</span>}
          </button>
          <section id={filtersId} aria-label="Filtros"
            className={`${ui.card} ${styles.filters} ${filtersOpen ? '' : styles.filtersClosed}`}>
            <SelectField label="Conta" value={accountId} onChange={(event) => update({ conta: event.target.value })}>
              <option value="">Todas</option>
              {accounts.map((account) => (
                <option key={account.id} value={account.id}>{account.active ? account.name : `${account.name} (arquivada)`}</option>
              ))}
            </SelectField>
            <SelectField label="Categoria" value={categoryId} onChange={(event) => update({ categoria: event.target.value })}>
              <option value="">Todas</option>
              <optgroup label="Despesas">
                {categories.filter((category) => category.type === 'EXPENSE').map((category) => (
                  <option key={category.id} value={category.id}>{category.name}</option>
                ))}
              </optgroup>
              <optgroup label="Receitas">
                {categories.filter((category) => category.type === 'INCOME').map((category) => (
                  <option key={category.id} value={category.id}>{category.name}</option>
                ))}
              </optgroup>
            </SelectField>
            <SelectField label="Tipo" value={type ?? ''} onChange={(event) => update({ tipo: event.target.value })}>
              <option value="">Todos</option>
              {FILTER_TYPES.map((option) => (
                <option key={option} value={option}>{TRANSACTION_TYPE_LABELS[option]}</option>
              ))}
            </SelectField>
            <label className={ui.checkbox}>
              <input type="checkbox" checked={includeCanceled}
                onChange={(event) => update({ canceladas: event.target.checked ? '1' : null })} />
              Mostrar canceladas
            </label>
          </section>
        </div>

        <div className={ui.listColumn}>
          {!ready && !error && <p className={ui.loading} role="status">Carregando movimentações…</p>}
          {error && <FormAlert {...error} />}

          {ready && items.length === 0 && (
            <section className={`${ui.card} ${ui.empty}`}>
              <p className={ui.muted}>Nenhuma movimentação neste mês.</p>
            </section>
          )}

          {ready && items.length > 0 && (
            <section className={ui.card}>
              <ul className={styles.list} aria-label="Movimentações do mês">
                {items.map((transaction) => (
                  <TransactionRow key={transaction.id} transaction={transaction} accounts={accounts} categories={categories} />
                ))}
              </ul>
            </section>
          )}

          {moreError && <FormAlert {...moreError} />}
          {ready && lastPage && lastPage.page + 1 < lastPage.totalPages && (
            <button type="button" className={`${ui.secondary} ${styles.more}`} disabled={busy} onClick={() => loadMore(lastPage)}>
              Carregar mais
            </button>
          )}
        </div>
      </div>
    </div>
  )
}

function Summary({ totals }: { totals: TransactionPage['totals'] }) {
  const result = sumMoney([totals.income, `-${totals.expense}`])
  return (
    <section className={`${ui.card} ${styles.summary}`} aria-label="Resumo do mês">
      <p className={ui.total}>
        <span className={ui.totalLabel}>Receitas</span>
        <span className={`${ui.totalValue} ${styles.positive}`}>{formatMoney(totals.income)}</span>
      </p>
      <p className={ui.total}>
        <span className={ui.totalLabel}>Despesas</span>
        <span className={`${ui.totalValue} ${ui.negative}`}>{formatMoney(totals.expense)}</span>
      </p>
      <p className={ui.total}>
        <span className={ui.totalLabel}>Resultado</span>
        <span className={result.startsWith('-') ? `${ui.totalValue} ${ui.negative}` : ui.totalValue}>
          {formatMoney(result)}
        </span>
      </p>
    </section>
  )
}

interface RowProps {
  transaction: Transaction
  accounts: Account[]
  categories: Category[]
}

function TransactionRow({ transaction, accounts, categories }: RowProps) {
  const accountName = (id: string | null) => accounts.find((account) => account.id === id)?.name ?? 'Conta'
  // A quitação não tem categoria: mostra a do lançamento que quitou; com vários, quantos (RN-17).
  const allocations = transaction.allocations ?? []
  const categoryId = transaction.categoryId ?? (allocations.length === 1 ? allocations[0].categoryId : null)
  const category = categories.find((option) => option.id === categoryId)
  const canceled = transaction.status === 'CANCELED'
  const transfer = transaction.type === 'TRANSFER'
  // O saldo inicial não é receita nem despesa: valor neutro, com o sinal do próprio número (RN-03).
  const opening = transaction.type === 'OPENING_BALANCE'
  const neutral = transfer || opening
  // O estorno devolve dinheiro ao cartão (RN-110): entra com sinal de mais.
  const refund = transaction.type === 'REFUND'
  // O dinheiro do empréstimo entra no saldo, mas não é receita (RN-101): sinal de mais, sem a cor de receita.
  const loanIn = transaction.type === 'LOAN_DISBURSEMENT'
  const comesIn = transaction.type === 'INCOME' || refund
  const amountClass = neutral || loanIn ? styles.amount
    : comesIn ? `${styles.amount} ${styles.positive}` : `${styles.amount} ${ui.negative}`
  const sign = neutral ? '' : comesIn || loanIn ? '+ ' : '− '
  const detail = transfer
    ? `${accountName(transaction.accountId)} → ${accountName(transaction.destinationAccountId)}`
    : opening ? accountName(transaction.accountId)
    : refund ? `Estorno · ${category?.name ?? 'Sem categoria'} · ${accountName(transaction.accountId)}`
    : loanIn ? `Empréstimo recebido · ${accountName(transaction.accountId)}`
      : allocations.length > 1 ? `${allocations.length} lançamentos · ${accountName(transaction.accountId)}`
        : `${category?.name ?? 'Sem categoria'} · ${accountName(transaction.accountId)}`

  return (
    <li>
      <Link to={`/movimentacoes/${transaction.id}`} className={canceled ? `${styles.row} ${styles.canceled}` : styles.row}>
        {opening ? (
          <span className={styles.transferIcon} aria-hidden="true"><Flag size={18} /></span>
        ) : transfer || !category ? (
          <span className={styles.transferIcon} aria-hidden="true"><ArrowLeftRight size={18} /></span>
        ) : (
          <span className={styles.icon} style={{ backgroundColor: category.color }} aria-hidden="true">
            <CategoryIcon name={category.icon} />
          </span>
        )}
        <span className={styles.info}>
          <span className={styles.description}>{transaction.description}</span>
          <span className={styles.meta}>{formatDate(transaction.date)} · {detail}</span>
        </span>
        {canceled && <span className={styles.tag}>Cancelada</span>}
        <span className={amountClass}>{sign}{formatMoney(transaction.amount)}</span>
      </Link>
    </li>
  )
}
