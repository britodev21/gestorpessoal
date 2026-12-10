import { ChevronLeft, ChevronRight } from 'lucide-react'
import { useCallback, useId, useMemo } from 'react'
import { Link, useSearchParams } from 'react-router'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData, type DataState } from '../../hooks/useTenantData'
import { createCategoryApi } from '../../services/categoryApi'
import { addDays, formatMonth, shortMonth } from '../../services/dates'
import { formatMoney, toCents } from '../../services/money'
import { createSummaryApi } from '../../services/summaryApi'
import { createTransactionApi } from '../../services/transactionApi'
import type { Category, Summary, SummaryPeriod, TransactionPage } from '../../services/types'
import { CategoryIcon } from '../categories/CategoryIcon'
import { Money } from '../dashboard/Money'
import { TrendBadge } from '../dashboard/OverviewCards'
import { change } from '../dashboard/trend'
import { DailyBars } from './DailyBars'
import styles from './Summary.module.css'

const VIEWS: { period: SummaryPeriod; label: string; query: string }[] = [
  { period: 'DAY', label: 'Dia', query: 'dia' },
  { period: 'WEEK', label: 'Semana', query: 'semana' },
  { period: 'MONTH', label: 'Mês', query: '' },
]

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/
const dayFormat = new Intl.DateTimeFormat('pt-BR', { weekday: 'short', day: 'numeric', month: 'short', timeZone: 'UTC' })

function viewFromQuery(value: string | null): SummaryPeriod {
  return VIEWS.find((view) => view.query !== '' && view.query === value)?.period ?? 'MONTH'
}

/** "janeiro de 2027", "11 a 17 de jan", "28 de dez a 3 de jan", "Hoje", "Ontem" ou "qua., 13 de jan.". */
function periodLabel(summary: Summary): string {
  if (summary.period === 'MONTH') return formatMonth(summary.from.slice(0, 7))
  if (summary.period === 'WEEK') {
    const [first, last] = [Number(summary.from.slice(8)), Number(summary.to.slice(8))]
    const [start, end] = [summary.from.slice(0, 7), summary.to.slice(0, 7)]
    return start === end
      ? `${first} a ${last} de ${shortMonth(end)}`
      : `${first} de ${shortMonth(start)} a ${last} de ${shortMonth(end)}`
  }
  if (summary.from === summary.today) return 'Hoje'
  if (summary.from === addDays(summary.today, -1)) return 'Ontem'
  return dayFormat.format(new Date(`${summary.from}T12:00:00Z`))
}

/**
 * Com o que a variação compara: o período anterior inteiro (decisão 155). Vai numa legenda só, embaixo dos números:
 * "vs semana anterior" em cada selo não cabe em meia tela de celular.
 */
function comparedWith(summary: Summary): string {
  if (summary.period === 'DAY') return 'Comparado com o dia anterior'
  if (summary.period === 'WEEK') return 'Comparado com a semana anterior'
  return `Comparado com ${formatMonth(summary.previous.from.slice(0, 7))}`
}

/**
 * O Resumo (docs/architecture.md §10.21): Dia, Semana ou Mês, com Entrou e Saiu em par, o gasto de cada dia e por
 * categoria. A visão e a data ficam na URL; sem data, o período de hoje no fuso do espaço (o servidor resolve).
 */
export function SummaryPage() {
  const { api } = useAuth()
  const summaryApi = useMemo(() => createSummaryApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const transactionApi = useMemo(() => createTransactionApi(api), [api])

  const [searchParams, setSearchParams] = useSearchParams()
  const period = viewFromQuery(searchParams.get('visao'))
  const rawDate = searchParams.get('data')
  const date = rawDate !== null && ISO_DATE.test(rawDate) ? rawDate : undefined

  const loadSummary = useCallback(() => summaryApi.getSummary(period, date), [summaryApi, period, date])
  const { state } = useTenantData(loadSummary)
  const loadCategories = useCallback(() => categoryApi.listCategories(), [categoryApi])
  const { state: categoriesState } = useTenantData(loadCategories)
  // No Dia, o que foi gasto vem da lista de Movimentações (decisão 158), no dia que o servidor resolveu.
  const day = state.status === 'ready' && state.data.period === 'DAY' ? state.data.from : null
  const loadSpent = useCallback(() => (day
    ? transactionApi.listTransactions({ from: day, to: day, type: 'EXPENSE', size: 100 })
    : Promise.resolve(null)), [transactionApi, day])
  const { state: spentState } = useTenantData(loadSpent)

  function go(changes: Record<string, string | null>) {
    const next = new URLSearchParams(searchParams)
    for (const [name, value] of Object.entries(changes)) {
      if (value) next.set(name, value)
      else next.delete(name)
    }
    setSearchParams(next, { replace: true })
  }

  const summary = state.status === 'ready' ? state.data : null
  const categories = categoriesState.status === 'ready' ? categoriesState.data : []
  const error = state.status === 'error' ? state.error : categoriesState.status === 'error' ? categoriesState.error : null
  const nothingSpent = summary !== null && toCents(summary.expense) === 0n && summary.categories.length === 0
  const incomeChange = summary ? change(summary.income, summary.previous.income) : null
  const expenseChange = summary ? change(summary.expense, summary.previous.expense) : null

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Resumo</h1>
      </header>

      <div className={styles.views} role="tablist" aria-label="Período">
        {VIEWS.map((view) => (
          <button key={view.period} type="button" role="tab" className={styles.view}
            aria-selected={period === view.period} onClick={() => go({ visao: view.query || null })}>
            {view.label}
          </button>
        ))}
      </div>

      {summary && (
        <div className={styles.nav}>
          <button type="button" className={styles.navButton} aria-label="Período anterior"
            onClick={() => go({ data: addDays(summary.from, -1) })}>
            <ChevronLeft size={20} aria-hidden="true" />
          </button>
          <p className={styles.navLabel}>{periodLabel(summary)}</p>
          <button type="button" className={styles.navButton} aria-label="Próximo período"
            disabled={summary.to >= summary.today} onClick={() => go({ data: addDays(summary.to, 1) })}>
            <ChevronRight size={20} aria-hidden="true" />
          </button>
        </div>
      )}

      {!summary && !error && <p className={ui.loading} role="status">Carregando resumo…</p>}
      {error && <FormAlert {...error} />}

      {summary && (
        <section className={`${ui.card} ${styles.numbers}`} aria-label="Números do período">
          <div className={styles.pair}>
            <p className={styles.tile}>
              <span className={styles.tileLabel}>Entrou</span>
              <Money value={summary.income} className={styles.tileValue} />
              <TrendBadge trend={incomeChange} upIsGood />
            </p>
            <p className={styles.tile}>
              <span className={styles.tileLabel}>Saiu</span>
              <Money value={summary.expense} className={styles.tileValue} />
              <TrendBadge trend={expenseChange} upIsGood={false} />
            </p>
          </div>
          {(incomeChange || expenseChange) && <p className={styles.compared}>{comparedWith(summary)}</p>}
          <p className={styles.result}>
            <span className={styles.tileLabel}>Sobrou</span>
            <span className={toCents(summary.result) < 0n ? `${styles.resultValue} ${ui.negative}` : styles.resultValue}>
              {formatMoney(summary.result)}
            </span>
          </p>
        </section>
      )}

      {summary && nothingSpent && (
        <section className={`${ui.card} ${ui.empty}`}>
          <p className={ui.muted}>Nenhum gasto neste período.</p>
        </section>
      )}

      {summary && !nothingSpent && (
        <div className={styles.panels}>
          {summary.period === 'DAY'
            ? <SpentCard state={spentState} categories={categories} />
            : <DailyCard key={summary.from} summary={summary} />}
          <CategoriesCard summary={summary} categories={categories} />
        </div>
      )}
    </div>
  )
}

function DailyCard({ summary }: { summary: Summary }) {
  const id = useId()
  return (
    <section className={ui.card} aria-labelledby={id}>
      <h2 id={id} className={styles.cardTitle}>Gasto por dia</h2>
      <DailyBars days={summary.days} today={summary.today} weekly={summary.period === 'WEEK'} />
    </section>
  )
}

/** Onde foi o dinheiro: as categorias da maior para a menor, com barra na cor da categoria e a porcentagem. */
function CategoriesCard({ summary, categories }: { summary: Summary; categories: Category[] }) {
  const id = useId()
  const total = summary.categories.reduce((sum, item) => sum + Number(toCents(item.amount)), 0)
  return (
    <section className={ui.card} aria-labelledby={id}>
      <h2 id={id} className={styles.cardTitle}>Onde foi o dinheiro</h2>
      <ul className={styles.categories} aria-labelledby={id}>
        {summary.categories.map((item) => {
          const category = categories.find((option) => option.id === item.categoryId)
          const share = total > 0 ? Math.round((Number(toCents(item.amount)) * 100) / total) : 0
          const color = category?.color ?? 'var(--color-muted)'
          return (
            <li key={item.categoryId} className={styles.category}>
              <span className={styles.categoryIcon} style={{ backgroundColor: color }} aria-hidden="true">
                <CategoryIcon name={category?.icon ?? 'tag'} size={16} />
              </span>
              <span className={styles.categoryName}>{category?.name ?? 'Categoria'}</span>
              <span className={styles.categoryValue}>{formatMoney(item.amount)}</span>
              <span className={styles.categoryShare}>{share}%</span>
              <span className={styles.track} aria-hidden="true">
                <span style={{ width: `${share}%`, backgroundColor: color }} />
              </span>
            </li>
          )
        })}
      </ul>
    </section>
  )
}

/** No Dia, o que foi gasto, como na lista de Movimentações; a quitação não tem categoria própria (RN-09). */
function SpentCard({ state, categories }: { state: DataState<TransactionPage | null>; categories: Category[] }) {
  const id = useId()
  return (
    <section className={ui.card} aria-labelledby={id}>
      <h2 id={id} className={styles.cardTitle}>O que foi gasto</h2>
      {state.status === 'loading' && <p className={ui.loading} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert {...state.error} />}
      {state.status === 'ready' && state.data && (
        <ul className={styles.spent} aria-labelledby={id}>
          {state.data.items.map((transaction) => {
            const category = categories.find((option) => option.id === transaction.categoryId)
            return (
              <li key={transaction.id}>
                <Link to={`/movimentacoes/${transaction.id}`} className={styles.spentRow}>
                  <span className={styles.categoryIcon} aria-hidden="true"
                    style={{ backgroundColor: category?.color ?? 'var(--color-muted)' }}>
                    <CategoryIcon name={category?.icon ?? 'tag'} size={16} />
                  </span>
                  <span className={styles.spentInfo}>
                    <span className={styles.spentName}>{transaction.description}</span>
                    <span className={styles.spentMeta}>{category?.name ?? 'Quitação'}</span>
                  </span>
                  <span className={styles.spentValue}>{`− ${formatMoney(transaction.amount)}`}</span>
                </Link>
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}
