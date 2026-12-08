import { useCallback, useMemo } from 'react'
import { Link } from 'react-router'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData } from '../../hooks/useTenantData'
import { createCategoryApi } from '../../services/categoryApi'
import { formatDate, todayIn } from '../../services/dates'
import { formatMoney } from '../../services/money'
import { createRecurrenceApi } from '../../services/recurrenceApi'
import type { Category, Recurrence } from '../../services/types'
import { CategoryIcon } from '../categories/CategoryIcon'
import { describeSchedule } from './recurrenceSchedule'
import { DIRECTION_LABELS } from './scheduleLabels'
import { ScheduleNav } from './ScheduleNav'
import styles from './Schedule.module.css'

/** Recorrências: as que ainda geram lançamentos e, recolhidas, as encerradas (architecture.md §10.5). */
export function RecurrencesPage() {
  const { api, activeTenant } = useAuth()
  const today = todayIn(activeTenant?.timezone)
  const recurrenceApi = useMemo(() => createRecurrenceApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([recurrenceApi.list(), categoryApi.listCategories()]),
    [recurrenceApi, categoryApi])
  const { state } = useTenantData(load)

  const rules = state.status === 'ready' ? state.data[0] : []
  const categories = state.status === 'ready' ? state.data[1] : []
  // Encerrada: a pessoa encerrou, ou o fim já passou. Com o fim à frente, a regra segue valendo mesmo depois de
  // ter gerado tudo (nextOccurrence nulo até 60 dias antes do fim).
  const isEnded = (rule: Recurrence) => !rule.active || (rule.endDate !== null && rule.endDate < today)
  const running = rules.filter((rule) => !isEnded(rule))
  const ended = rules.filter(isEnded)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>A pagar e receber</h1>
        <Link to="/previstos/recorrencias/nova" className={ui.primary}>Nova recorrência</Link>
      </header>

      <ScheduleNav />

      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando recorrências…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}

      {state.status === 'ready' && rules.length === 0 && (
        <section className={`${ui.card} ${ui.empty}`}>
          <p className={ui.muted}>Nenhuma recorrência ainda.</p>
          <p className={ui.muted}>
            Contas que se repetem, como aluguel, internet ou salário, entram aqui uma vez e viram lançamentos
            a pagar ou a receber sozinhas.
          </p>
        </section>
      )}

      {running.length > 0 && (
        <section className={ui.card}>
          <ul className={styles.list} aria-label="Recorrências">
            {running.map((rule) => <RuleRow key={rule.id} rule={rule} ended={false} categories={categories} />)}
          </ul>
        </section>
      )}

      {ended.length > 0 && (
        <details className={`${ui.card} ${ui.archived}`}>
          <summary>Encerradas ({ended.length})</summary>
          <ul className={styles.list} aria-label="Recorrências encerradas">
            {ended.map((rule) => <RuleRow key={rule.id} rule={rule} ended categories={categories} />)}
          </ul>
        </details>
      )}
    </div>
  )
}

function RuleRow({ rule, ended, categories }: { rule: Recurrence; ended: boolean; categories: Category[] }) {
  const category = categories.find((option) => option.id === rule.categoryId)
  return (
    <li className={styles.item}>
      <Link to={`/previstos/recorrencias/${rule.id}`} className={styles.row}>
        {category && (
          <span className={styles.icon} style={{ backgroundColor: category.color }} aria-hidden="true">
            <CategoryIcon name={category.icon} />
          </span>
        )}
        <span className={styles.info}>
          <span className={styles.description}>{rule.description}</span>
          <span className={styles.meta}>{describeSchedule(rule.frequency, rule.intervalCount, rule.startDate)}</span>
          <span className={styles.meta}>
            {rule.nextOccurrence ? `Próxima: ${formatDate(rule.nextOccurrence)}`
              : !ended && rule.endDate ? `Até ${formatDate(rule.endDate)}` : 'Sem próximas'}
          </span>
        </span>
        <span className={styles.values}>
          <span className={styles.amount}>{formatMoney(rule.amount)}</span>
          <span className={styles.tag}>{DIRECTION_LABELS[rule.direction]}</span>
        </span>
      </Link>
    </li>
  )
}
