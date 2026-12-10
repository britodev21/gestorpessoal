import { ChevronLeft, ChevronRight } from 'lucide-react'
import { useCallback, useMemo, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData } from '../../hooks/useTenantData'
import { createCategoryApi } from '../../services/categoryApi'
import { createDashboardApi } from '../../services/dashboardApi'
import { formatMonth, isMonth, shiftMonth } from '../../services/dates'
import { formatMoney } from '../../services/money'
import type { Agenda, Category, ScheduledEntry } from '../../services/types'
import { dayAndMonth, dayTitle, WEEKDAY_HEADERS, weeksOf } from './agendaCalendar'
import styles from './Agenda.module.css'
import { entryPath, isOpen, statusLabel } from './scheduleLabels'
import { ScheduleNav } from './ScheduleNav'

/** /previstos/agenda: os lançamentos do mês por dia (RN-41) e o saldo previsto de cada dia (RN-42). */
export function AgendaPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const param = searchParams.get('mes')
  const month = isMonth(param) ? param : undefined
  const { api } = useAuth()
  const dashboardApi = useMemo(() => createDashboardApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([dashboardApi.getAgenda(month), categoryApi.listCategories()]),
    [dashboardApi, categoryApi, month])
  const { state } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>A pagar e receber</h1>
      </header>
      <ScheduleNav />
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando agenda…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <AgendaView key={state.data[0].month} agenda={state.data[0]} categories={state.data[1]}
          onMonth={(next) => setSearchParams({ mes: next })} />
      )}
    </div>
  )
}

interface AgendaViewProps {
  agenda: Agenda
  categories: Category[]
  onMonth: (month: string) => void
}

function AgendaView({ agenda, categories, onMonth }: AgendaViewProps) {
  const byDay = useMemo(() => {
    const days = new Map<string, ScheduledEntry[]>()
    agenda.entries.forEach((entry) => days.set(entry.dueDate, [...(days.get(entry.dueDate) ?? []), entry]))
    return days
  }, [agenda.entries])
  // Ao entrar: hoje, se é o mês atual; senão, o primeiro dia com lançamento; senão, o dia 1.
  const initial = agenda.today.startsWith(agenda.month) ? agenda.today
    : agenda.entries[0]?.dueDate ?? `${agenda.month}-01`
  const [selected, setSelected] = useState(initial)
  const weeks = weeksOf(agenda.month)

  return (
    <>
      <section className={ui.card} aria-labelledby="agenda-mes">
        <div className={styles.monthBar}>
          <button type="button" className={styles.monthButton} aria-label="Mês anterior"
            onClick={() => onMonth(shiftMonth(agenda.month, -1))}>
            <ChevronLeft size={20} aria-hidden="true" />
          </button>
          <h2 id="agenda-mes" className={styles.monthTitle}>{formatMonth(agenda.month)}</h2>
          <button type="button" className={styles.monthButton} aria-label="Próximo mês"
            onClick={() => onMonth(shiftMonth(agenda.month, 1))}>
            <ChevronRight size={20} aria-hidden="true" />
          </button>
        </div>
        <table className={styles.calendar}>
          <thead>
            <tr>
              {WEEKDAY_HEADERS.map((weekday) => (
                <th key={weekday.name} scope="col"><abbr title={weekday.name}>{weekday.letter}</abbr></th>
              ))}
            </tr>
          </thead>
          <tbody>
            {weeks.map((week) => (
              <tr key={week.find(Boolean) ?? ''}>
                {week.map((date, index) => (
                  <td key={date ?? `vazio-${index}`}>
                    {date && (
                      <DayCell date={date} entries={byDay.get(date) ?? []} today={date === agenda.today}
                        selected={date === selected} onSelect={() => setSelected(date)} />
                    )}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
        <p className={styles.legend}>
          <span><i className={`${styles.dot} ${styles.out}`} aria-hidden="true" />a pagar</span>
          <span><i className={`${styles.dot} ${styles.in}`} aria-hidden="true" />a receber</span>
          <span><i className={`${styles.dot} ${styles.late}`} aria-hidden="true" />atrasado</span>
        </p>
      </section>
      <DayPanel date={selected} entries={byDay.get(selected) ?? []} categories={categories}
        projected={agenda.projection.find((day) => day.date === selected)?.balance ?? null} />
    </>
  )
}

interface DayCellProps {
  date: string
  entries: ScheduledEntry[]
  today: boolean
  selected: boolean
  onSelect: () => void
}

/** Um dia: o número, marcas de a pagar, a receber e atrasado; no desktop, até 2 lançamentos e "+N". */
function DayCell({ date, entries, today, selected, onSelect }: DayCellProps) {
  const label = `${dayAndMonth(date)}, ${entries.length === 0 ? 'nada'
    : `${entries.length} ${entries.length === 1 ? 'lançamento' : 'lançamentos'}`}`
  const className = [styles.day, today ? styles.today : '', selected ? styles.selected : ''].filter(Boolean).join(' ')
  return (
    <button type="button" className={className} aria-label={label} aria-pressed={selected} onClick={onSelect}>
      <span className={styles.dayNumber}>{Number(date.slice(8, 10))}</span>
      <span className={styles.marks} aria-hidden="true">
        {entries.some((entry) => entry.direction === 'OUT' && entry.status !== 'OVERDUE') && <i className={`${styles.dot} ${styles.out}`} />}
        {entries.some((entry) => entry.direction === 'IN' && entry.status !== 'OVERDUE') && <i className={`${styles.dot} ${styles.in}`} />}
        {entries.some((entry) => entry.status === 'OVERDUE') && <i className={`${styles.dot} ${styles.late}`} />}
      </span>
      <span className={styles.preview} aria-hidden="true">
        {entries.slice(0, 2).map((entry) => (
          <span key={entry.id} className={`${styles.previewItem} ${entry.status === 'OVERDUE' ? styles.previewLate
            : entry.direction === 'IN' ? styles.previewIn : styles.previewOut}`}>{entry.description}</span>
        ))}
        {entries.length > 2 && <span className={styles.previewMore}>+{entries.length - 2}</span>}
      </span>
    </button>
  )
}

interface DayPanelProps {
  date: string
  entries: ScheduledEntry[]
  categories: Category[]
  projected: string | null
}

/** O dia escolhido: o saldo previsto no fim dele (de hoje em diante) e os lançamentos, com "Pagar" ou "Receber". */
function DayPanel({ date, entries, categories, projected }: DayPanelProps) {
  return (
    <section className={ui.card} aria-labelledby="agenda-dia">
      <h3 id="agenda-dia" className={styles.dayTitle}>{dayTitle(date)}</h3>
      {projected && (
        <p className={styles.projected}>
          Saldo previsto no fim do dia: <strong>{formatMoney(projected)}</strong>
        </p>
      )}
      {entries.length === 0 ? <p className={ui.muted}>Nada neste dia.</p> : (
        <ul className={styles.entries} aria-label="Lançamentos do dia">
          {entries.map((entry) => {
            const category = categories.find((option) => option.id === entry.categoryId)
            const verb = entry.direction === 'IN' ? 'Receber' : 'Pagar'
            return (
              <li key={entry.id} className={styles.entry}>
                <Link to={entryPath(entry)} className={styles.entryName}>{entry.description}</Link>
                <span className={entry.direction === 'IN' ? `${styles.amount} ${styles.amountIn}` : styles.amount}>
                  {formatMoney(isOpen(entry.status) ? entry.remainingAmount : entry.amount)}
                </span>
                <span className={styles.entryMeta}>
                  <span className={entry.status === 'OVERDUE' ? `${styles.tag} ${styles.tagLate}` : styles.tag}>
                    {statusLabel(entry.status, entry.direction)}
                  </span>
                  {category ? category.name : entry.sourceType === 'INVOICE' ? 'Fatura do cartão' : ''}
                </span>
                {isOpen(entry.status) && (
                  <Link to={`/previstos/quitar?ids=${entry.id}`} className={styles.settle}
                    aria-label={`${verb} ${entry.description}`}>{verb}</Link>
                )}
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}
