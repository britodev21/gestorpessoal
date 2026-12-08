import { useCallback, useMemo } from 'react'
import { Link } from 'react-router'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData } from '../../hooks/useTenantData'
import { createCategoryApi } from '../../services/categoryApi'
import { formatDate } from '../../services/dates'
import { createInstallmentApi } from '../../services/installmentApi'
import { formatMoney } from '../../services/money'
import type { Category, InstallmentPlan } from '../../services/types'
import { CategoryIcon } from '../categories/CategoryIcon'
import { PLAN_STATUS_LABELS } from './scheduleLabels'
import { ScheduleNav } from './ScheduleNav'
import styles from './Schedule.module.css'

/** Parcelamentos de boleto e carnê, do mais recente ao mais antigo (architecture.md §10.5). */
export function InstallmentPlansPage() {
  const { api } = useAuth()
  const installmentApi = useMemo(() => createInstallmentApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([installmentApi.list(), categoryApi.listCategories()]),
    [installmentApi, categoryApi])
  const { state } = useTenantData(load)
  const plans = state.status === 'ready' ? state.data[0] : []
  const categories = state.status === 'ready' ? state.data[1] : []

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>A pagar e receber</h1>
        <Link to="/previstos/parcelamentos/novo" className={ui.primary}>Novo parcelamento</Link>
      </header>

      <ScheduleNav />

      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando parcelamentos…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}

      {state.status === 'ready' && plans.length === 0 && (
        <section className={`${ui.card} ${ui.empty}`}>
          <p className={ui.muted}>Nenhum parcelamento ainda.</p>
          <p className={ui.muted}>
            Boletos e carnês parcelados entram aqui de uma vez: cada parcela vira um lançamento a pagar.
          </p>
        </section>
      )}

      {plans.length > 0 && (
        <section className={ui.card}>
          <ul className={styles.list} aria-label="Parcelamentos">
            {plans.map((plan) => <PlanRow key={plan.id} plan={plan} categories={categories} />)}
          </ul>
        </section>
      )}
    </div>
  )
}

function PlanRow({ plan, categories }: { plan: InstallmentPlan; categories: Category[] }) {
  const category = categories.find((option) => option.id === plan.categoryId)
  return (
    <li className={styles.item}>
      <Link to={`/previstos/parcelamentos/${plan.id}`} className={styles.row}>
        {category && (
          <span className={styles.icon} style={{ backgroundColor: category.color }} aria-hidden="true">
            <CategoryIcon name={category.icon} />
          </span>
        )}
        <span className={styles.info}>
          <span className={styles.description}>{plan.description}</span>
          <span className={styles.meta}>{plan.paidCount} de {plan.installmentCount} quitadas</span>
          {plan.nextDueDate && (
            <span className={styles.meta}>Próximo vencimento {formatDate(plan.nextDueDate)}</span>
          )}
        </span>
        <span className={styles.values}>
          <span className={styles.amount}>{formatMoney(plan.totalAmount)}</span>
          <span className={styles.tag}>{PLAN_STATUS_LABELS[plan.status]}</span>
        </span>
      </Link>
    </li>
  )
}
