import { useCallback, useMemo, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { FormField } from '../../components/FormField'
import { SelectField } from '../../components/SelectField'
import { TextAreaField } from '../../components/TextAreaField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createAccountApi } from '../../services/accountApi'
import { formatDate, todayIn } from '../../services/dates'
import { formatMoney, formatMoneyInput, parseMoneyInput, sumMoney } from '../../services/money'
import { createScheduleApi, type ScheduleApi } from '../../services/scheduleApi'
import type { Account, AllocationInput, PaymentMethod, ScheduledEntry, SettlementInput } from '../../services/types'
import { PAYMENT_METHOD_LABELS, PAYMENT_METHOD_OPTIONS } from '../transactions/transactionTypes'
import { SETTLE_VERB, isOpen } from './scheduleLabels'
import styles from './Schedule.module.css'

/** Os ids da URL (?ids=a,b), sem repetidos, na ordem em que vieram. */
function idsFrom(value: string | null): string[] {
  return [...new Set((value ?? '').split(',').map((id) => id.trim()).filter(Boolean))]
}

/** Registrar a quitação de um ou mais lançamentos da mesma direção (RN-15, architecture.md §10.4). */
export function SettlementPage() {
  const [searchParams] = useSearchParams()
  const ids = useMemo(() => idsFrom(searchParams.get('ids')), [searchParams])
  const { api } = useAuth()
  const scheduleApi = useMemo(() => createScheduleApi(api), [api])
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const load = useCallback(() => Promise.all([
    accountApi.listAccounts(),
    Promise.all(ids.map((id) => scheduleApi.getEntry(id))),
  ]), [accountApi, scheduleApi, ids])
  const { state } = useTenantData(load)
  const entries = state.status === 'ready' ? state.data[1] : []
  const direction = entries[0]?.direction ?? 'OUT'
  // Só lançamentos em aberto, todos da mesma direção, podem ser quitados juntos; a fatura é paga sozinha (decisão 78).
  const mixedInvoice = entries.length > 1 && entries.some((entry) => entry.sourceType === 'INVOICE')
  const valid = entries.length > 0 && !mixedInvoice
    && entries.every((entry) => isOpen(entry.status) && entry.direction === direction)

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>{SETTLE_VERB[direction].title}</h1>
        <Link to={direction === 'IN' ? '/previstos?direcao=IN' : '/previstos'}>Voltar para a lista</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {(state.status === 'error' || (state.status === 'ready' && !valid)) && (
        <section className={`${ui.card} ${ui.empty}`}>
          <p className={ui.muted}>
            {mixedInvoice ? 'A fatura é paga sozinha. Volte e escolha só ela.' : 'Escolha lançamentos em aberto da mesma aba.'}
          </p>
          <Link to="/previstos">Voltar para a lista</Link>
        </section>
      )}
      {state.status === 'ready' && valid && (
        <SettlementForm entries={entries} accounts={state.data[0]} scheduleApi={scheduleApi} />
      )}
    </div>
  )
}

interface AllocationState {
  amount: string
  interest: string
  discount: string
  extrasOpen: boolean
}

interface SettlementFormProps {
  entries: ScheduledEntry[]
  accounts: Account[]
  scheduleApi: ScheduleApi
}

function SettlementForm({ entries, accounts, scheduleApi }: SettlementFormProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { activeTenant } = useAuth()
  const today = todayIn(activeTenant?.timezone)
  const direction = entries[0].direction
  const verb = SETTLE_VERB[direction]
  // Quem paga ou recebe é uma conta que não é cartão (RN-15); a fatura vai para o cartão como transferência (RN-96).
  const activeAccounts = accounts.filter((account) => account.active && account.type !== 'CREDIT_CARD')
  // Conta padrão: a prevista do primeiro lançamento que tiver uma ativa.
  const suggested = entries.map((entry) => entry.accountId)
    .find((id) => id !== null && activeAccounts.some((account) => account.id === id))

  const [accountId, setAccountId] = useState(suggested ?? '')
  const [date, setDate] = useState(today)
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod | ''>('')
  const [description, setDescription] = useState(
    entries.length === 1 ? entries[0].description : `${verb.many} ${entries.length} lançamentos`)
  const [notes, setNotes] = useState('')
  const [allocations, setAllocations] = useState<AllocationState[]>(entries.map((entry) => ({
    amount: formatMoneyInput(entry.remainingAmount), interest: '', discount: '', extrasOpen: false,
  })))
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)
  const submitting = useRef(false)

  function change(index: number, changes: Partial<AllocationState>) {
    setAllocations((current) => current.map((allocation, i) => (i === index ? { ...allocation, ...changes } : allocation)))
  }

  /** Valor digitado como string decimal da API; vazio vale zero nos opcionais. */
  const valueOf = (text: string) => (text.trim() ? parseMoneyInput(text) : null)
  const total = sumMoney(allocations.flatMap((allocation) => {
    const parts = [valueOf(allocation.amount) ?? '0.00', valueOf(allocation.interest) ?? '0.00']
    const discount = valueOf(allocation.discount)
    return discount ? [...parts, `-${discount}`] : parts
  }))

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (submitting.current) return
    const errors: Record<string, string> = {}
    if (!accountId) errors.accountId = 'Escolha a conta.'
    if (!date) errors.date = 'Informe a data.'
    else if (date > today) errors.date = 'A data não pode estar no futuro.'
    if (!description.trim()) errors.description = 'Informe a descrição.'
    const inputs: AllocationInput[] = []
    allocations.forEach((allocation, index) => {
      const field = `allocations[${index}].`
      const amount = valueOf(allocation.amount)
      const interest = valueOf(allocation.interest)
      const discount = valueOf(allocation.discount)
      if (amount === null || amount.startsWith('-') || amount === '0.00') {
        errors[`${field}amount`] = 'O valor deve ser maior que zero.'
      }
      if (allocation.interest.trim() && (interest === null || interest.startsWith('-'))) {
        errors[`${field}interestAmount`] = 'Valor inválido. Use o formato 1.234,56.'
      }
      if (allocation.discount.trim() && (discount === null || discount.startsWith('-'))) {
        errors[`${field}discountAmount`] = 'Valor inválido. Use o formato 1.234,56.'
      }
      inputs.push({
        scheduledEntryId: entries[index].id,
        amount: amount ?? '',
        interestAmount: interest && interest !== '0.00' ? interest : null,
        discountAmount: discount && discount !== '0.00' ? discount : null,
      })
    })
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0) return

    const input: SettlementInput = {
      accountId,
      date,
      description: description.trim(),
      paymentMethod: paymentMethod || null,
      notes: notes.trim() || null,
      allocations: inputs,
    }
    submitting.current = true
    setSaving(true)
    try {
      await scheduleApi.settle(input)
      navigate(direction === 'IN' ? '/previstos?direcao=IN' : '/previstos')
    } catch (error) {
      const errors = fieldErrorsOf(error)
      setFieldErrors(errors)
      setFormError(Object.keys(errors).length > 0 ? null : toFormError(error))
      submitting.current = false
      setSaving(false)
    }
  }

  return (
    <section className={ui.card}>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}

        <SelectField label="Conta" value={accountId} onChange={(e) => setAccountId(e.target.value)}
          error={fieldErrors.accountId}>
          <option value="">Escolha a conta</option>
          {activeAccounts.map((account) => <option key={account.id} value={account.id}>{account.name}</option>)}
        </SelectField>
        <FormField label="Data" type="date" value={date} max={today} onChange={(e) => setDate(e.target.value)}
          error={fieldErrors.date} />
        <SelectField label="Meio de pagamento" value={paymentMethod}
          onChange={(e) => setPaymentMethod(e.target.value as PaymentMethod | '')} error={fieldErrors.paymentMethod}>
          <option value="">Não informado</option>
          {PAYMENT_METHOD_OPTIONS.map((option) => (
            <option key={option} value={option}>{PAYMENT_METHOD_LABELS[option]}</option>
          ))}
        </SelectField>
        <FormField label="Descrição" value={description} onChange={(e) => setDescription(e.target.value)}
          maxLength={255} error={fieldErrors.description} autoComplete="off" />

        {entries.map((entry, index) => {
          const allocation = allocations[index]
          const field = `allocations[${index}].`
          const entryError = fieldErrors[`${field}scheduledEntryId`]
          return (
            <fieldset key={entry.id} className={styles.allocation} aria-label={entry.description}>
              <legend>
                <strong>{entry.description}</strong>{' '}
                <span className={ui.muted}>vence {formatDate(entry.dueDate)} · falta {formatMoney(entry.remainingAmount)}</span>
              </legend>
              {entryError && <p className={ui.negative}>{entryError}</p>}
              <FormField label="Valor a quitar" value={allocation.amount} inputMode="decimal" autoComplete="off"
                onChange={(e) => change(index, { amount: e.target.value })} error={fieldErrors[`${field}amount`]} />
              {entry.sourceType === 'INVOICE' ? null : !allocation.extrasOpen ? (
                <button type="button" className={styles.linkButton}
                  onClick={() => change(index, { extrasOpen: true })}>Juros ou desconto</button>
              ) : (
                <div className={styles.extras}>
                  <FormField label="Juros" value={allocation.interest} inputMode="decimal" placeholder="0,00"
                    autoComplete="off" onChange={(e) => change(index, { interest: e.target.value })}
                    error={fieldErrors[`${field}interestAmount`]} />
                  <FormField label="Desconto" value={allocation.discount} inputMode="decimal" placeholder="0,00"
                    autoComplete="off" onChange={(e) => change(index, { discount: e.target.value })}
                    error={fieldErrors[`${field}discountAmount`]} />
                </div>
              )}
            </fieldset>
          )
        })}

        <p className={ui.total}>Total: {formatMoney(total)}</p>
        <TextAreaField label="Observações" value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={1000}
          error={fieldErrors.notes} />

        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={!online || saving}>Salvar</button>
        </div>
      </form>
    </section>
  )
}
