import { CreditCard as CardIcon, Repeat } from 'lucide-react'
import { useCallback, useMemo, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { SelectField } from '../../components/SelectField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData } from '../../hooks/useTenantData'
import { createCategoryApi } from '../../services/categoryApi'
import { addDays, formatDate, todayIn } from '../../services/dates'
import { formatMoney } from '../../services/money'
import { createScheduleApi } from '../../services/scheduleApi'
import type { Category, EntryFilters, EntryPage, ScheduledEntry } from '../../services/types'
import { CategoryIcon } from '../categories/CategoryIcon'
import {
  DIRECTION_LABELS, PERIODS, SETTLE_VERB, SITUATIONS, directionFromQuery, isOpen, periodFromQuery, situationFromQuery,
  statusLabel,
} from './scheduleLabels'
import { ScheduleNav } from './ScheduleNav'
import styles from './Schedule.module.css'

const PAGE_SIZE = 50

/**
 * A pagar e receber: abas por direção, situação e período na URL, totais e quitação dos selecionados (architecture.md
 * §10.4 e §10.20).
 */
export function ScheduledEntriesPage() {
  const { api, activeTenant } = useAuth()
  const scheduleApi = useMemo(() => createScheduleApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])

  const [searchParams, setSearchParams] = useSearchParams()
  const direction = directionFromQuery(searchParams.get('direcao'))
  const situation = situationFromQuery(searchParams.get('situacao'))
  const period = periodFromQuery(searchParams.get('periodo'))
  // O período só vale para "Em aberto" e só limita o futuro: sem início, os atrasados aparecem sempre (§10.20).
  const today = todayIn(activeTenant?.timezone)
  const to = situation === 'OPEN' && period !== null ? addDays(today, period) : undefined
  const filters = useMemo<EntryFilters>(() => ({ direction, situation, to, size: PAGE_SIZE }), [direction, situation, to])

  const loadCategories = useCallback(() => categoryApi.listCategories(), [categoryApi])
  const { state: categoriesState } = useTenantData(loadCategories)
  const loadFirstPage = useCallback(() => scheduleApi.listEntries({ ...filters, page: 0 }), [scheduleApi, filters])
  const { state } = useTenantData(loadFirstPage)

  // Páginas seguintes e seleção, ligadas aos filtros em que foram feitas: trocar de aba ou situação recomeça.
  const [more, setMore] = useState<{ filters: EntryFilters; pages: EntryPage[] } | null>(null)
  const extraPages = more && more.filters === filters ? more.pages : []
  const [selection, setSelection] = useState<{ filters: EntryFilters; ids: string[] } | null>(null)
  const selected = selection && selection.filters === filters ? selection.ids : []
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

  function toggle(id: string) {
    const ids = selected.includes(id) ? selected.filter((other) => other !== id) : [...selected, id]
    setSelection({ filters, ids })
  }

  async function loadMore(last: EntryPage) {
    if (loadingMore.current) return
    loadingMore.current = true
    setBusy(true)
    setMoreError(null)
    try {
      const next = await scheduleApi.listEntries({ ...filters, page: last.page + 1 })
      setMore({ filters, pages: [...extraPages, next] })
    } catch (error) {
      setMoreError(toFormError(error))
    } finally {
      loadingMore.current = false
      setBusy(false)
    }
  }

  const categories = categoriesState.status === 'ready' ? categoriesState.data : []
  const ready = state.status === 'ready' && categoriesState.status === 'ready'
  const firstPage = state.status === 'ready' ? state.data : null
  const lastPage = extraPages.at(-1) ?? firstPage
  const items = firstPage ? [...firstPage.items, ...extraPages.flatMap((page) => page.items)] : []
  // A ordem da quitação segue a da lista (vencimento), não a dos cliques.
  const selectedInOrder = items.filter((entry) => selected.includes(entry.id)).map((entry) => entry.id)
  const error = state.status === 'error' ? state.error : categoriesState.status === 'error' ? categoriesState.error : null
  const verb = SETTLE_VERB[direction]

  return (
    <div className={`${ui.page} ${ui.wide}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>A pagar e receber</h1>
        <Link to={`/previstos/novo?direcao=${direction}`} className={ui.primary}>
          {direction === 'OUT' ? 'Novo a pagar' : 'Novo a receber'}
        </Link>
      </header>

      <ScheduleNav />

      <div className={styles.tabs} role="tablist" aria-label="Direção">
        {(['OUT', 'IN'] as const).map((option) => (
          <button key={option} type="button" role="tab" className={styles.tab} aria-selected={direction === option}
            onClick={() => update({ direcao: option === 'IN' ? 'IN' : null })}>
            {DIRECTION_LABELS[option]}
          </button>
        ))}
      </div>

      <div className={ui.split}>
        <div className={ui.aside}>
          {firstPage && (
            <section className={`${ui.card} ${styles.summary}`} aria-label="Totais">
              <p className={ui.total}>
                <span className={ui.totalLabel}>Em aberto</span>
                <span className={ui.totalValue}>{formatMoney(firstPage.totals.open)}</span>
              </p>
              <p className={ui.total}>
                <span className={ui.totalLabel}>Atrasado</span>
                <span className={`${ui.totalValue} ${firstPage.totals.overdue !== '0.00' ? ui.negative : ''}`}>
                  {formatMoney(firstPage.totals.overdue)}
                </span>
              </p>
            </section>
          )}

          <div className={styles.toolbar}>
            <div className={styles.filters}>
              <SelectField label="Situação" value={SITUATIONS.find((option) => option.situation === situation)?.query ?? ''}
                onChange={(event) => update({ situacao: event.target.value || null })}>
                {SITUATIONS.map((option) => <option key={option.situation} value={option.query}>{option.label}</option>)}
              </SelectField>
              {situation === 'OPEN' && (
                <div className={styles.periods} role="group" aria-label="Período">
                  {PERIODS.map((option) => (
                    <button key={option.label} type="button" className={styles.period} aria-pressed={period === option.period}
                      onClick={() => update({ periodo: option.query || null })}>
                      {option.label}
                    </button>
                  ))}
                </div>
              )}
            </div>
            {selectedInOrder.length > 0 && (
              <Link to={`/previstos/quitar?ids=${selectedInOrder.join(',')}`} className={ui.primary}>{verb.selected}</Link>
            )}
          </div>
        </div>

        <div className={ui.listColumn}>
          {!ready && !error && <p className={ui.loading} role="status">Carregando lançamentos…</p>}
          {error && <FormAlert {...error} />}

          {ready && items.length === 0 && (
            <section className={`${ui.card} ${ui.empty}`}>
              {to ? (
                <>
                  <p className={ui.muted}>{`Nada vence nos próximos ${period} dias.`}</p>
                  <button type="button" className={ui.secondary} onClick={() => update({ periodo: 'tudo' })}>Ver tudo</button>
                </>
              ) : (
                <p className={ui.muted}>Nada por aqui.</p>
              )}
            </section>
          )}

          {ready && items.length > 0 && (
            <section className={ui.card}>
              <ul className={styles.list} aria-label="Lançamentos">
                {items.map((entry) => (
                  <EntryRow key={entry.id} entry={entry} categories={categories} selected={selected.includes(entry.id)}
                    onToggle={() => toggle(entry.id)} />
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

interface EntryRowProps {
  entry: ScheduledEntry
  categories: Category[]
  selected: boolean
  onToggle: () => void
}

function EntryRow({ entry, categories, selected, onToggle }: EntryRowProps) {
  const category = categories.find((option) => option.id === entry.categoryId)
  const open = isOpen(entry.status)
  const partial = open && entry.paidAmount !== '0.00'
  // A fatura do cartão leva à fatura (o mês dela é o do vencimento, RN-92); ela não é editada à mão.
  const invoice = entry.sourceType === 'INVOICE' && entry.creditCardId !== null
  const to = invoice ? `/cartoes/${entry.creditCardId}/faturas/${entry.dueDate.slice(0, 7)}` : `/previstos/${entry.id}`
  return (
    <li className={styles.item}>
      {open && (
        <input type="checkbox" className={styles.check} checked={selected} onChange={onToggle}
          aria-label={`Selecionar ${entry.description}`} />
      )}
      <Link to={to} className={styles.row}>
        {invoice && (
          <span className={styles.icon} style={{ backgroundColor: 'var(--color-primary)' }} aria-hidden="true">
            <CardIcon size={18} />
          </span>
        )}
        {category && (
          <span className={styles.icon} style={{ backgroundColor: category.color }} aria-hidden="true">
            <CategoryIcon name={category.icon} />
          </span>
        )}
        <span className={styles.info}>
          <span className={styles.description}>
            {entry.sourceType === 'RECURRENCE' && (
              <span role="img" aria-label="Recorrente" title="Recorrente" className={styles.repeat}>
                <Repeat size={14} aria-hidden="true" />
              </span>
            )}
            {entry.description}
          </span>
          <span className={styles.meta}>
            Vence {formatDate(entry.dueDate)}{category ? ` · ${category.name}` : invoice ? ' · Fatura do cartão' : ''}
          </span>
        </span>
        <span className={styles.values}>
          <span className={styles.amount}>{formatMoney(entry.amount)}</span>
          {partial && <span className={styles.meta}>Falta {formatMoney(entry.remainingAmount)}</span>}
          <span className={entry.status === 'OVERDUE' ? `${styles.tag} ${styles.overdue}` : styles.tag}>
            {statusLabel(entry.status, entry.direction)}
          </span>
        </span>
      </Link>
    </li>
  )
}
