import { useCallback, useMemo, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { FormField } from '../../components/FormField'
import { SelectField } from '../../components/SelectField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createCategoryApi } from '../../services/categoryApi'
import { formatMoney, parseMoneyInput, toCents } from '../../services/money'
import { createNotificationApi, type NotificationApi } from '../../services/notificationApi'
import type { Category, NotificationPreferences, SpendingLimit } from '../../services/types'
import styles from './Notifications.module.css'

/** /notificacoes/preferencias: o que a pessoa recebe e os limites de gasto do espaço (RN-130, RN-134). */
export function NotificationPreferencesPage() {
  const { api } = useAuth()
  const notificationApi = useMemo(() => createNotificationApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([notificationApi.preferences(), notificationApi.limits(),
    categoryApi.listCategories()]), [notificationApi, categoryApi])
  const { state, reload } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Preferências de notificação</h1>
        <Link to="/notificacoes">Voltar para notificações</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <>
          <PreferencesForm initial={state.data[0]} notificationApi={notificationApi} />
          <Limits key={state.data[1].map((limit) => limit.id).join()} limits={state.data[1]} categories={state.data[2]} notificationApi={notificationApi} onChange={reload} />
        </>
      )}
    </div>
  )
}

function PreferencesForm({ initial, notificationApi }: { initial: NotificationPreferences; notificationApi: NotificationApi }) {
  const online = useOnlineStatus()
  const [due, setDue] = useState(initial.dueEnabled)
  const [days, setDays] = useState(String(initial.dueDaysBefore))
  const [summary, setSummary] = useState(initial.invoiceSummaryEnabled)
  const [every, setEvery] = useState(String(initial.invoiceSummaryEveryDays))
  const [spending, setSpending] = useState(initial.spendingEnabled)
  const [email, setEmail] = useState(initial.emailEnabled)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<FormError | null>(null)
  const [saved, setSaved] = useState(false)
  const [busy, setBusy] = useState(false)

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const errors: Record<string, string> = {}
    const daysValue = Number(days)
    const everyValue = Number(every)
    if (!/^\d+$/.test(days.trim()) || daysValue > 15) errors.dueDaysBefore = 'Use de 0 a 15 dias.'
    if (!/^\d+$/.test(every.trim()) || everyValue < 1 || everyValue > 30) errors.invoiceSummaryEveryDays = 'Use de 1 a 30 dias.'
    setFieldErrors(errors)
    setError(null)
    setSaved(false)
    if (Object.keys(errors).length > 0) return
    setBusy(true)
    try {
      await notificationApi.savePreferences({
        dueEnabled: due, dueDaysBefore: daysValue, invoiceSummaryEnabled: summary, invoiceSummaryEveryDays: everyValue,
        spendingEnabled: spending, emailEnabled: email,
      })
      setSaved(true)
    } catch (failure) {
      const fields = fieldErrorsOf(failure)
      setFieldErrors(fields)
      setError(Object.keys(fields).length > 0 ? null : toFormError(failure))
    }
    setBusy(false)
  }

  return (
    <section className={ui.card} aria-labelledby="receber-titulo">
      <h2 id="receber-titulo" className={ui.subtitle}>O que você recebe neste espaço</h2>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {error && <FormAlert title={error.title} detail={error.detail} />}
        <fieldset className={styles.group}>
          <legend className={styles.legend}>Vencimentos</legend>
          <label className={ui.checkbox}>
            <input type="checkbox" checked={due} onChange={(e) => setDue(e.target.checked)} />
            Avisar vencimentos
          </label>
          <div className={styles.short}>
            <FormField label="Dias de antecedência" value={days} onChange={(e) => setDays(e.target.value)}
              inputMode="numeric" maxLength={2} error={fieldErrors.dueDaysBefore} disabled={!due} autoComplete="off" />
          </div>
          <p className={styles.hint}>Avisa antes, no dia e, se continuar em aberto, no dia seguinte. 0 avisa só no dia.</p>
        </fieldset>
        <fieldset className={styles.group}>
          <legend className={styles.legend}>Cartões</legend>
          <label className={ui.checkbox}>
            <input type="checkbox" checked={summary} onChange={(e) => setSummary(e.target.checked)} />
            Resumo da fatura do cartão
          </label>
          <div className={styles.short}>
            <FormField label="A cada quantos dias" value={every} onChange={(e) => setEvery(e.target.value)}
              inputMode="numeric" maxLength={2} error={fieldErrors.invoiceSummaryEveryDays} disabled={!summary}
              autoComplete="off" />
          </div>
        </fieldset>
        <fieldset className={styles.group}>
          <legend className={styles.legend}>Gastos</legend>
          <label className={ui.checkbox}>
            <input type="checkbox" checked={spending} onChange={(e) => setSpending(e.target.checked)} />
            Alertas de limite de gasto
          </label>
          <p className={styles.hint}>Avisa quando os gastos do mês chegam a 80% e a 100% de um limite abaixo.</p>
        </fieldset>
        <label className={ui.checkbox}>
          <input type="checkbox" checked={email} onChange={(e) => setEmail(e.target.checked)} />
          Receber também por e-mail (um resumo por dia)
        </label>
        {saved && <p className={ui.notice} role="status">Preferências salvas.</p>}
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={!online || busy}>Salvar preferências</button>
        </div>
      </form>
    </section>
  )
}

function Limits({ limits, categories, notificationApi, onChange }:
  { limits: SpendingLimit[]; categories: Category[]; notificationApi: NotificationApi; onChange: () => void }) {
  const online = useOnlineStatus()
  const hasTotal = limits.some((limit) => limit.categoryId === null)
  const taken = new Set(limits.map((limit) => limit.categoryId))
  const options = categories.filter((category) => category.type === 'EXPENSE' && category.active && !taken.has(category.id))
  const [categoryId, setCategoryId] = useState(hasTotal ? options[0]?.id ?? '' : '')
  const [amount, setAmount] = useState('')
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<FormError | null>(null)
  const [busy, setBusy] = useState(false)
  const canAdd = !hasTotal || options.length > 0

  async function act(action: () => Promise<unknown>) {
    setBusy(true)
    setError(null)
    try {
      await action()
      onChange()
    } catch (failure) {
      const fields = fieldErrorsOf(failure)
      setFieldErrors(fields)
      setError(Object.keys(fields).length > 0 ? null : toFormError(failure))
    }
    setBusy(false)
  }

  async function add(event: FormEvent) {
    event.preventDefault()
    const value = amount.trim() ? parseMoneyInput(amount) : null
    if (value === null || toCents(value) <= 0n) {
      setFieldErrors({ amount: 'Informe um valor maior que zero.' })
      return
    }
    setFieldErrors({})
    await act(() => notificationApi.addLimit(categoryId || null, value))
    setAmount('')
  }

  return (
    <section className={ui.card} aria-labelledby="limites-titulo">
      <h2 id="limites-titulo" className={ui.subtitle}>Limites do mês</h2>
      <p className={ui.muted}>Valem para todo o espaço. Os gastos são as despesas do mês, como no início.</p>
      {error && <FormAlert title={error.title} detail={error.detail} />}
      {limits.length > 0 && (
        <ul className={styles.limits} aria-label="Limites do mês">
          {limits.map((limit) => {
            const name = limit.categoryName ?? 'Total do mês'
            return (
              <li key={limit.id} className={styles.limit}>
                <span className={styles.limitInfo}>
                  <span className={styles.title}>{name}</span>
                  <span className={styles.body}>
                    {formatMoney(limit.spent)} de {formatMoney(limit.amount)} ({limit.percent}%)
                  </span>
                  <span className={styles.meter} aria-hidden="true">
                    <span className={limit.percent >= 100 ? `${styles.fill} ${styles.over}` : styles.fill}
                      style={{ width: `${Math.min(limit.percent, 100)}%` }} />
                  </span>
                </span>
                <button type="button" className={ui.danger} aria-label={`Remover limite de ${name}`}
                  disabled={!online || busy} onClick={() => act(() => notificationApi.removeLimit(limit.id))}>
                  Remover
                </button>
              </li>
            )
          })}
        </ul>
      )}
      {canAdd && (
        <form className={styles.addLimit} onSubmit={add} noValidate>
          <SelectField label="Categoria do limite" value={categoryId} onChange={(e) => setCategoryId(e.target.value)}
            error={fieldErrors.categoryId}>
            {!hasTotal && <option value="">Total do mês</option>}
            {options.map((category) => <option key={category.id} value={category.id}>{category.name}</option>)}
          </SelectField>
          <FormField label="Valor do limite" value={amount} onChange={(e) => setAmount(e.target.value)}
            inputMode="decimal" placeholder="0,00" error={fieldErrors.amount} autoComplete="off" />
          <button type="submit" className={ui.secondary} disabled={!online || busy}>Adicionar limite</button>
        </form>
      )}
    </section>
  )
}
