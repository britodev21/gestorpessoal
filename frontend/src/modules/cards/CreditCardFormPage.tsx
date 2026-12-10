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
import { createCreditCardApi, type CreditCardApi } from '../../services/creditCardApi'
import { todayIn } from '../../services/dates'
import { formatMoneyInput, parseMoneyInput } from '../../services/money'
import type { CardBrand, CreditCard } from '../../services/types'
import { CARD_BRANDS, dayMonth, shortMonthLabel } from './cardLabels'
import styles from './Cards.module.css'
import { closingDate, dueDate, firstMonth } from './invoiceCalendar'

/** /cartoes/novo e /cartoes/:id/editar (docs/architecture.md §10.6). */
export function CreditCardFormPage() {
  const { id } = useParams()
  const { api } = useAuth()
  const cardApi = useMemo(() => createCreditCardApi(api), [api])
  const load = useCallback(() => (id ? cardApi.getCard(id) : Promise.resolve(null)), [cardApi, id])
  const { state } = useTenantData(load)

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>{id ? 'Editar cartão' : 'Novo cartão'}</h1>
        <Link to={id ? `/cartoes/${id}` : '/contas'}>{id ? 'Voltar para o cartão' : 'Voltar para contas'}</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <CardForm key={state.data?.id ?? 'novo'} initial={state.data} cardApi={cardApi} />
      )}
    </div>
  )
}

/** Dia de 1 a 31 digitado; nulo se vazio ou inválido. */
function dayOf(text: string): number | null {
  const day = Number(text.trim())
  return text.trim() && Number.isInteger(day) && day >= 1 && day <= 31 ? day : null
}

function CardForm({ initial, cardApi }: { initial: CreditCard | null; cardApi: CreditCardApi }) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { activeTenant } = useAuth()
  const today = todayIn(activeTenant?.timezone)
  const [name, setName] = useState(initial?.name ?? '')
  const [brand, setBrand] = useState<CardBrand | ''>(initial?.brand ?? '')
  const [limit, setLimit] = useState(initial ? formatMoneyInput(initial.creditLimit) : '')
  const [closing, setClosing] = useState(initial ? String(initial.closingDay) : '')
  const [due, setDue] = useState(initial ? String(initial.dueDay) : '')
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)
  const archived = initial !== null && !initial.active

  // A fatura em que cairia uma compra feita hoje, com os dias digitados (RN-92, RN-93).
  const closingDay = dayOf(closing)
  const dueDay = dayOf(due)
  const next = closingDay !== null && dueDay !== null
    ? firstMonth(today, (month) => closingDate(month, closingDay, dueDay))
    : null

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const errors: Record<string, string> = {}
    if (!name.trim()) errors.name = 'Informe o nome.'
    if (!brand) errors.brand = 'Escolha a bandeira.'
    const creditLimit = limit.trim() ? parseMoneyInput(limit) : null
    if (!limit.trim()) errors.creditLimit = 'Informe o limite.'
    else if (creditLimit === null) errors.creditLimit = 'Valor inválido. Use o formato 1.234,56.'
    else if (creditLimit.startsWith('-')) errors.creditLimit = 'O limite não pode ser negativo.'
    if (!closing.trim()) errors.closingDay = 'Informe o dia de fechamento.'
    else if (closingDay === null) errors.closingDay = 'Use um dia de 1 a 31.'
    if (!due.trim()) errors.dueDay = 'Informe o dia de vencimento.'
    else if (dueDay === null) errors.dueDay = 'Use um dia de 1 a 31.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0 || !brand || creditLimit === null || closingDay === null || dueDay === null) {
      return
    }

    const input = { name: name.trim(), brand, creditLimit, closingDay, dueDay }
    setSaving(true)
    try {
      const saved = initial ? await cardApi.updateCard(initial.id, input) : await cardApi.createCard(input)
      navigate(`/cartoes/${saved.id}`)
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
        {archived && (
          <div className={ui.notice}>
            <p className={ui.muted}>Cartão arquivado. Reative para editar.</p>
          </div>
        )}
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}

        <FormField label="Nome" value={name} onChange={(e) => setName(e.target.value)} maxLength={100}
          error={fieldErrors.name} disabled={archived} autoComplete="off" />
        <SelectField label="Bandeira" value={brand} onChange={(e) => setBrand(e.target.value as CardBrand | '')}
          error={fieldErrors.brand} disabled={archived}>
          <option value="">Escolha a bandeira</option>
          {CARD_BRANDS.map((option) => <option key={option.brand} value={option.brand}>{option.label}</option>)}
        </SelectField>
        <FormField label="Limite" value={limit} onChange={(e) => setLimit(e.target.value)} inputMode="decimal"
          placeholder="0,00" error={fieldErrors.creditLimit} disabled={archived} autoComplete="off" />
        <div className={styles.days}>
          <FormField label="Dia de fechamento" value={closing} onChange={(e) => setClosing(e.target.value)}
            inputMode="numeric" maxLength={2} error={fieldErrors.closingDay} disabled={archived} autoComplete="off" />
          <FormField label="Dia de vencimento" value={due} onChange={(e) => setDue(e.target.value)}
            inputMode="numeric" maxLength={2} error={fieldErrors.dueDay} disabled={archived} autoComplete="off" />
        </div>
        {next && closingDay !== null && dueDay !== null && (
          <p className={styles.hint}>
            Fatura de {shortMonthLabel(next, today)}: fecha {dayMonth(closingDate(next, closingDay, dueDay))}, vence{' '}
            {dayMonth(dueDate(next, dueDay))}
          </p>
        )}
        {initial && <p className={styles.hint}>Mudar os dias vale só para as faturas criadas depois.</p>}

        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={archived || !online || saving}>Salvar</button>
        </div>
      </form>
    </section>
  )
}
