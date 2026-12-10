import { useCallback, useMemo, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { FormField } from '../../components/FormField'
import { SelectField } from '../../components/SelectField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createCategoryApi } from '../../services/categoryApi'
import { createCreditCardApi, type CreditCardApi } from '../../services/creditCardApi'
import { shiftMonth, todayIn } from '../../services/dates'
import { formatMoney, parseMoneyInput, toCents } from '../../services/money'
import type { Category, CreditCard, Invoice } from '../../services/types'
import { monthLabel } from './cardLabels'
import styles from './Cards.module.css'

/** A categoria sugerida para encargos (RN-114). */
const CHARGE_CATEGORY = 'Impostos e taxas'

function useInvoice() {
  const { id = '', mes = '' } = useParams()
  const { api } = useAuth()
  const cardApi = useMemo(() => createCreditCardApi(api), [api])
  return { id, mes, cardApi }
}

/** /cartoes/:id/faturas/:mes/encargo: anuidade, IOF, juros ou tarifa numa fatura escolhida (§10.12, RN-114). */
export function ChargePage() {
  const { id, mes, cardApi } = useInvoice()
  const { api } = useAuth()
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([cardApi.getCard(id), categoryApi.listCategories()]),
    [cardApi, categoryApi, id])
  const { state } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Lançar encargo</h1>
        <Link to={`/cartoes/${id}/faturas/${mes}`}>Voltar para a fatura</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <ChargeForm card={state.data[0]} month={mes} categories={state.data[1]} cardApi={cardApi} />
      )}
    </div>
  )
}

function ChargeForm({ card, month, categories, cardApi }: {
  card: CreditCard; month: string; categories: Category[]; cardApi: CreditCardApi
}) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { activeTenant } = useAuth()
  const options = categories.filter((category) => category.type === 'EXPENSE' && category.active)
  const [description, setDescription] = useState('')
  const [amount, setAmount] = useState('')
  const [categoryId, setCategoryId] = useState(options.find((option) => option.name === CHARGE_CATEGORY)?.id ?? '')
  const [date, setDate] = useState(todayIn(activeTenant?.timezone))
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const errors: Record<string, string> = {}
    const value = amount.trim() ? parseMoneyInput(amount) : null
    if (!description.trim()) errors.description = 'Informe a descrição.'
    if (!amount.trim()) errors.amount = 'Informe o valor.'
    else if (value === null || toCents(value) <= 0n) errors.amount = 'Informe um valor maior que zero.'
    if (!categoryId) errors.categoryId = 'Escolha a categoria.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0 || value === null) return
    setSaving(true)
    try {
      await cardApi.charge(card.id, month, { description: description.trim(), amount: value, categoryId, date })
      navigate(`/cartoes/${card.id}/faturas/${month}`)
    } catch (error) {
      const errors = fieldErrorsOf(error)
      setFieldErrors(errors)
      setFormError(Object.keys(errors).length > 0 ? null : toFormError(error))
      setSaving(false)
    }
  }

  return (
    <section className={ui.card}>
      <p className={ui.muted}>Fatura de {monthLabel(month)} · {card.name}</p>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}
        <FormField label="Descrição" value={description} onChange={(e) => setDescription(e.target.value)}
          maxLength={255} placeholder="Anuidade, IOF, juros…" error={fieldErrors.description} autoComplete="off" />
        <FormField label="Valor" value={amount} onChange={(e) => setAmount(e.target.value)} inputMode="decimal"
          placeholder="0,00" error={fieldErrors.amount} autoComplete="off" />
        <SelectField label="Categoria" value={categoryId} onChange={(e) => setCategoryId(e.target.value)}
          error={fieldErrors.categoryId}>
          <option value="">Escolha a categoria</option>
          {options.map((option) => <option key={option.id} value={option.id}>{option.name}</option>)}
        </SelectField>
        <FormField label="Data" type="date" value={date} onChange={(e) => setDate(e.target.value)}
          error={fieldErrors.date} />
        <p className={styles.hint}>O encargo entra nesta fatura, qualquer que seja a data.</p>
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={!online || saving}>Lançar</button>
        </div>
      </form>
    </section>
  )
}

/** /cartoes/:id/faturas/:mes/levar-saldo: o restante (ou o crédito) vai para a fatura seguinte (§10.12, RN-115). */
export function CarryOverPage() {
  const { id, mes, cardApi } = useInvoice()
  const load = useCallback(() => cardApi.getInvoice(id, mes), [cardApi, id, mes])
  const { state } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Levar o saldo para a próxima fatura</h1>
        <Link to={`/cartoes/${id}/faturas/${mes}`}>Voltar para a fatura</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && <CarryOverForm cardId={id} invoice={state.data} cardApi={cardApi} />}
    </div>
  )
}

function CarryOverForm({ cardId, invoice, cardApi }: { cardId: string; invoice: Invoice; cardApi: CreditCardApi }) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const next = shiftMonth(invoice.month, 1)
  const credit = toCents(invoice.credit ?? '0') > 0n
  const [interest, setInterest] = useState('')
  const [iof, setIof] = useState('')
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const errors: Record<string, string> = {}
    const interestValue = interest.trim() ? parseMoneyInput(interest) : null
    const iofValue = iof.trim() ? parseMoneyInput(iof) : null
    if (interest.trim() && interestValue === null) errors.interest = 'Valor inválido. Use o formato 1.234,56.'
    if (iof.trim() && iofValue === null) errors.iof = 'Valor inválido. Use o formato 1.234,56.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0) return
    setSaving(true)
    try {
      await cardApi.carryOver(cardId, invoice.month, { interest: interestValue, iof: iofValue })
      navigate(`/cartoes/${cardId}/faturas/${next}`)
    } catch (error) {
      const errors = fieldErrorsOf(error)
      setFieldErrors(errors)
      setFormError(Object.keys(errors).length > 0 ? null : toFormError(error))
      setSaving(false)
    }
  }

  return (
    <section className={ui.card}>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        <p>
          {credit
            ? `Levar o crédito de ${formatMoney(invoice.credit)} para a fatura de ${monthLabel(next)}.`
            : `Levar ${formatMoney(invoice.remainingAmount)} para a fatura de ${monthLabel(next)}.`}
        </p>
        <p className={styles.hint}>
          {credit
            ? 'O crédito sai desta fatura e desconta da próxima.'
            : 'O restante sai desta fatura, que fica paga com o que já foi pago, e entra na próxima. Juros e IOF, se o banco cobrou, entram como encargos.'}
        </p>
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}
        {!credit && (
          <>
            <FormField label="Juros (opcional)" value={interest} onChange={(e) => setInterest(e.target.value)}
              inputMode="decimal" placeholder="0,00" error={fieldErrors.interest} autoComplete="off" />
            <FormField label="IOF (opcional)" value={iof} onChange={(e) => setIof(e.target.value)}
              inputMode="decimal" placeholder="0,00" error={fieldErrors.iof} autoComplete="off" />
          </>
        )}
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={!online || saving}>Levar o saldo</button>
        </div>
      </form>
    </section>
  )
}
