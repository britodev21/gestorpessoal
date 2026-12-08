import { useCallback, useId, useMemo, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { TextAreaField } from '../../components/TextAreaField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createCategoryApi } from '../../services/categoryApi'
import { formatDate } from '../../services/dates'
import { createInstallmentApi, type InstallmentApi } from '../../services/installmentApi'
import { formatMoney } from '../../services/money'
import type { Category, Installment, InstallmentPlan } from '../../services/types'
import { PLAN_STATUS_LABELS, statusLabel } from './scheduleLabels'
import styles from './Schedule.module.css'

const LIST_PATH = '/previstos/parcelamentos'

/**
 * Um parcelamento: o plano e as parcelas, com o contratado ao lado do vigente quando a parcela foi
 * renegociada (RN-30), e o cancelamento com motivo (RN-35).
 */
export function InstallmentPlanPage() {
  const { id = '' } = useParams()
  const { api } = useAuth()
  const installmentApi = useMemo(() => createInstallmentApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([installmentApi.get(id), categoryApi.listCategories()]),
    [installmentApi, categoryApi, id])
  const { state } = useTenantData(load)
  const plan = state.status === 'ready' ? state.data[0] : null

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>{plan?.description ?? 'Parcelamento'}</h1>
        <Link to={LIST_PATH}>Voltar para a lista</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {plan && state.status === 'ready' && (
        <PlanDetail plan={plan} categories={state.data[1]} installmentApi={installmentApi} />
      )}
    </div>
  )
}

interface PlanDetailProps {
  plan: InstallmentPlan
  categories: Category[]
  installmentApi: InstallmentApi
}

function PlanDetail({ plan, categories, installmentApi }: PlanDetailProps) {
  const titleId = useId()
  const [error, setError] = useState<FormError | null>(null)
  const category = categories.find((option) => option.id === plan.categoryId)
  return (
    <section className={ui.card}>
      <div className={styles.section}>
        {error && <FormAlert title={error.title} detail={error.detail} />}
        <p className={styles.planHeader}>
          <span className={styles.tag}>{PLAN_STATUS_LABELS[plan.status]}</span>
          {category && <span className={styles.meta}>{category.name}</span>}
        </p>
        <p className={styles.planSummary}>
          {formatMoney(plan.totalAmount)} em {plan.installmentCount}x · {plan.paidCount} de {plan.installmentCount} quitadas
        </p>
        {plan.nextDueDate && <p className={ui.muted}>Próximo vencimento {formatDate(plan.nextDueDate)}</p>}
        {plan.status === 'CANCELED' && <p className={ui.notice}>Cancelado: {plan.cancelReason}</p>}
      </div>

      <section className={ui.infoBlock} aria-labelledby={titleId}>
        <h2 id={titleId} className={ui.subtitle}>Parcelas</h2>
        <ul className={styles.list} aria-label="Parcelas">
          {(plan.installments ?? []).map((installment) => (
            <InstallmentRow key={installment.number} installment={installment} />
          ))}
        </ul>
      </section>

      {plan.status === 'ACTIVE' && (
        <CancelPlan plan={plan} installmentApi={installmentApi} onError={(cause) => setError(toFormError(cause))} />
      )}
    </section>
  )
}

/** Parcela k: o vencimento e o valor vigentes, com o contratado entre parênteses quando mudou (RN-30). */
function InstallmentRow({ installment }: { installment: Installment }) {
  const { entry } = installment
  const movedDate = entry.dueDate !== installment.dueDate
  const changedAmount = entry.amount !== installment.amount
  return (
    <li className={styles.item}>
      <Link to={`/previstos/${entry.id}`} className={styles.row}>
        <span className={styles.info}>
          <span className={styles.description}>Parcela {installment.number}</span>
          <span className={styles.meta}>
            Vence {formatDate(entry.dueDate)}
            {movedDate && <span className={styles.was}> (era {formatDate(installment.dueDate)})</span>}
          </span>
        </span>
        <span className={styles.values}>
          <span className={styles.amount}>{formatMoney(entry.amount)}</span>
          {changedAmount && <span className={styles.was}> (era {formatMoney(installment.amount)})</span>}
          <span className={entry.status === 'OVERDUE' ? `${styles.tag} ${styles.overdue}` : styles.tag}>
            {statusLabel(entry.status, 'OUT')}
          </span>
        </span>
      </Link>
    </li>
  )
}

interface CancelPlanProps {
  plan: InstallmentPlan
  installmentApi: InstallmentApi
  onError: (error: unknown) => void
}

/** Cancelar com motivo: as parcelas sem pagamento são canceladas; as pagas ou pagas em parte ficam (RN-35). */
function CancelPlan({ plan, installmentApi, onError }: CancelPlanProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const [open, setOpen] = useState(false)
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | undefined>()
  const [busy, setBusy] = useState(false)
  const busyRef = useRef(false)

  async function confirm() {
    if (busyRef.current) return
    if (!reason.trim()) {
      setError('Informe o motivo.')
      return
    }
    busyRef.current = true
    setBusy(true)
    setError(undefined)
    try {
      await installmentApi.cancel(plan.id, reason.trim())
      navigate(LIST_PATH)
    } catch (cancelError) {
      const fields = fieldErrorsOf(cancelError)
      if (fields.reason) setError(fields.reason)
      else onError(cancelError)
      busyRef.current = false
      setBusy(false)
    }
  }

  if (!open) {
    return (
      <div className={`${ui.actions} ${ui.dangerZone}`}>
        <button type="button" className={ui.danger} onClick={() => setOpen(true)} disabled={!online}>
          Cancelar parcelamento
        </button>
      </div>
    )
  }
  return (
    <div className={`${ui.dangerZone} ${styles.section}`} role="group" aria-label="Cancelar parcelamento">
      <TextAreaField label="Motivo do cancelamento" value={reason} onChange={(e) => setReason(e.target.value)}
        maxLength={255} error={error} />
      <p className={ui.muted}>As parcelas sem pagamento são canceladas. As pagas ou pagas em parte continuam.</p>
      <div className={ui.actions}>
        <button type="button" className={ui.dangerSolid} onClick={confirm} disabled={!online || busy}>
          Confirmar cancelamento
        </button>
        <button type="button" className={ui.secondary} onClick={() => setOpen(false)} disabled={busy}>Voltar</button>
      </div>
    </div>
  )
}
