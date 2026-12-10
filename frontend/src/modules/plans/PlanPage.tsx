import { Check } from 'lucide-react'
import { useCallback, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router'
import { toFormError, type FormError } from '../../components/apiErrors'
import { ConfirmAction } from '../../components/ConfirmAction'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { formatDate, formatInstantDate } from '../../services/dates'
import { formatMoney } from '../../services/money'
import { redirectTo } from '../../services/redirect'
import { createSubscriptionApi } from '../../services/subscriptionApi'
import type { SubscriptionView } from '../../services/types'
import styles from './Plan.module.css'

const FREE_FEATURES = ['Contas e cartões', 'Movimentações e categorias', 'A pagar e receber, recorrências e parcelamentos',
  'Visão geral e agenda']
const PRO_FEATURES = ['Importar extratos', 'Cartão avançado: estorno, encargo e levar saldo', 'Empréstimos e financiamentos',
  'Notificações e limites de gasto', 'Compartilhar o espaço com outras pessoas']

/** "Pro · teste até 24/12/2026", "Pro · cortesia", "Grátis"... e a linha de baixo, quando houver. */
function situation(view: SubscriptionView, timeZone?: string): { label: string; note?: string } {
  const periodEnd = view.currentPeriodEnd ? formatDate(view.currentPeriodEnd) : null
  switch (view.status) {
    case 'TRIALING':
      return { label: view.trialEndsAt ? `Pro · teste até ${formatInstantDate(view.trialEndsAt, timeZone)}` : 'Pro · teste' }
    case 'COURTESY':
      return { label: 'Pro · cortesia', note: 'Este espaço tem o Pro sem custo.' }
    case 'ACTIVE':
      return { label: 'Pro', note: periodEnd ? `Renova em ${periodEnd}` : undefined }
    case 'PAST_DUE':
      return { label: 'Pro · pagamento pendente', note: 'Regularize o pagamento no Mercado Pago para continuar no Pro.' }
    case 'CANCELED':
      return { label: periodEnd ? `Pro até ${periodEnd} · cancelado` : 'Pro · cancelado' }
    default:
      return { label: 'Grátis' }
  }
}

/** /plano: o plano em vigor, o que o Pro inclui, assinar e cancelar (docs/architecture.md §10.16, RN-140 a RN-146). */
export function PlanPage() {
  const { api, activeTenant } = useAuth()
  const online = useOnlineStatus()
  const [search] = useSearchParams()
  const subscriptionApi = useMemo(() => createSubscriptionApi(api), [api])
  const load = useCallback(() => subscriptionApi.get(), [subscriptionApi])
  const { state, reload } = useTenantData(load)
  const [error, setError] = useState<FormError | null>(null)
  const [busy, setBusy] = useState(false)
  const returned = search.has('preapproval_id')

  async function subscribe() {
    setBusy(true)
    setError(null)
    try {
      const { url } = await subscriptionApi.checkout()
      redirectTo(url)
    } catch (failure) {
      setError(toFormError(failure))
      setBusy(false)
    }
  }

  async function cancel() {
    setError(null)
    try {
      await subscriptionApi.cancel()
      reload()
    } catch (failure) {
      setError(toFormError(failure))
    }
  }

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <div>
          <h1 className={ui.title}>Plano</h1>
          {activeTenant && <p className={ui.muted}>{activeTenant.name}</p>}
        </div>
      </header>
      {state.status === 'loading' && <p className={ui.loading} role="status">Carregando plano…</p>}
      {state.status === 'error' && <FormAlert {...state.error} />}
      {error && <FormAlert {...error} />}
      {returned && (
        <p className={ui.notice} role="status">
          Pagamento em processamento. O Pro entra assim que o Mercado Pago confirmar.
        </p>
      )}
      {state.status === 'ready' && (() => {
        const view = state.data
        const current = situation(view, activeTenant?.timezone)
        const subscribed = view.status === 'ACTIVE' || view.status === 'PAST_DUE'
        const canSubscribe = view.status !== 'COURTESY' && !subscribed
        return (
          <>
            <section className={`${ui.card} ${styles.current}`} aria-labelledby="plano-atual">
              <p className={ui.muted} id="plano-atual">Plano atual</p>
              <p className={styles.currentLabel}>{current.label}</p>
              {current.note && <p className={ui.muted}>{current.note}</p>}
            </section>

            <div className={styles.plans}>
              <section className={ui.card} aria-labelledby="plano-gratis">
                <h2 id="plano-gratis" className={ui.subtitle}>Grátis</h2>
                <p className={styles.price}>R$ 0</p>
                <FeatureList items={FREE_FEATURES} />
              </section>
              <section className={`${ui.card} ${styles.pro}`} aria-labelledby="plano-pro">
                <h2 id="plano-pro" className={ui.subtitle}>Pro</h2>
                <p className={styles.price}>{formatMoney(view.price)} por mês</p>
                <p className={ui.muted}>Tudo do Grátis e mais:</p>
                <FeatureList items={PRO_FEATURES} />
                {view.owner && canSubscribe && (
                  <div className={styles.action}>
                    <button type="button" className={ui.primary} onClick={subscribe}
                      aria-busy={busy || undefined} disabled={!online || busy || !view.paymentAvailable}>
                      Assinar o Pro
                    </button>
                    {!view.paymentAvailable && <p className={ui.muted}>O pagamento ainda não está disponível.</p>}
                    {view.paymentAvailable && (
                      <p className={ui.muted}>O pagamento é feito no Mercado Pago, todo mês. Cancele quando quiser.</p>
                    )}
                  </div>
                )}
              </section>
            </div>

            {!view.owner && <p className={ui.muted}>Só o dono do espaço assina ou cancela o plano.</p>}

            {view.owner && subscribed && (
              <div className={ui.dangerZone}>
                <ConfirmAction label="Cancelar assinatura" confirmLabel="Confirmar cancelamento" disabled={!online}
                  message="O Pro continua até o fim do período já pago. Depois, o espaço volta para o Grátis sem perder nada."
                  onConfirm={cancel} />
              </div>
            )}
          </>
        )
      })()}
    </div>
  )
}

function FeatureList({ items }: { items: string[] }) {
  return (
    <ul className={styles.features}>
      {items.map((item) => (
        <li key={item}><Check size={16} aria-hidden="true" className={styles.check} />{item}</li>
      ))}
    </ul>
  )
}
