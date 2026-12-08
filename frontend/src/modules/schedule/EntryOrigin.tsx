import { CalendarRange, Repeat } from 'lucide-react'
import { useCallback, useMemo } from 'react'
import { Link } from 'react-router'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData } from '../../hooks/useTenantData'
import { createInstallmentApi } from '../../services/installmentApi'
import { createRecurrenceApi } from '../../services/recurrenceApi'
import type { ScheduledEntry } from '../../services/types'
import styles from './Schedule.module.css'

/**
 * De onde veio o lançamento, com link (architecture.md §10.5): "Gerado pela recorrência {descrição}" ou
 * "Parcela k de N de {descrição}". O manual não mostra nada.
 */
export function EntryOrigin({ entry }: { entry: ScheduledEntry }) {
  if (entry.sourceType === 'RECURRENCE' && entry.recurrenceRuleId) {
    return <RecurrenceOrigin ruleId={entry.recurrenceRuleId} />
  }
  if (entry.sourceType === 'INSTALLMENT' && entry.installmentPlanId && entry.installmentNumber) {
    return <InstallmentOrigin planId={entry.installmentPlanId} number={entry.installmentNumber} />
  }
  return null
}

function RecurrenceOrigin({ ruleId }: { ruleId: string }) {
  const { api } = useAuth()
  const recurrenceApi = useMemo(() => createRecurrenceApi(api), [api])
  const load = useCallback(() => recurrenceApi.get(ruleId), [recurrenceApi, ruleId])
  const { state } = useTenantData(load)
  const text = state.status === 'ready'
    ? `Gerado pela recorrência ${state.data.description}`
    : 'Gerado por uma recorrência'
  return (
    <p className={styles.origin}>
      <Repeat size={16} aria-hidden="true" />
      <Link to={`/previstos/recorrencias/${ruleId}`}>{text}</Link>
    </p>
  )
}

function InstallmentOrigin({ planId, number }: { planId: string; number: number }) {
  const { api } = useAuth()
  const installmentApi = useMemo(() => createInstallmentApi(api), [api])
  const load = useCallback(() => installmentApi.get(planId), [installmentApi, planId])
  const { state } = useTenantData(load)
  const text = state.status === 'ready'
    ? `Parcela ${number} de ${state.data.installmentCount} de ${state.data.description}`
    : `Parcela ${number} de um parcelamento`
  return (
    <p className={styles.origin}>
      <CalendarRange size={16} aria-hidden="true" />
      <Link to={`/previstos/parcelamentos/${planId}`}>{text}</Link>
    </p>
  )
}
