import { useCallback, useId, useMemo, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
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
import { createCategoryApi } from '../../services/categoryApi'
import { formatDate, formatInstantDate, todayIn } from '../../services/dates'
import { formatMoney, formatMoneyInput, parseMoneyInput } from '../../services/money'
import { createScheduleApi, type ScheduleApi } from '../../services/scheduleApi'
import type { Account, Category, EntryDirection, EntryInput, ScheduledEntry } from '../../services/types'
import { EntryOrigin } from './EntryOrigin'
import { DIRECTION_LABELS, SETTLE_VERB, directionFromQuery, isOpen } from './scheduleLabels'
import styles from './Schedule.module.css'

/** A lista na aba da direção. */
function listPathFor(direction: EntryDirection) {
  return direction === 'IN' ? '/previstos?direcao=IN' : '/previstos'
}

/** Cadastrar, ver, editar e cancelar um lançamento previsto (architecture.md §10.4). */
export function ScheduledEntryFormPage() {
  const { id } = useParams()
  const [searchParams] = useSearchParams()
  const { api } = useAuth()
  const scheduleApi = useMemo(() => createScheduleApi(api), [api])
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([
    accountApi.listAccounts(),
    categoryApi.listCategories(),
    id ? scheduleApi.getEntry(id) : Promise.resolve(null),
  ]), [accountApi, categoryApi, scheduleApi, id])
  const { state } = useTenantData(load)
  const entry = state.status === 'ready' ? state.data[2] : null
  const direction = entry?.direction ?? directionFromQuery(searchParams.get('direcao'))
  const noun = direction === 'OUT' ? 'a pagar' : 'a receber'
  const title = !id ? `Novo ${noun}`
    : entry?.sourceType === 'INVOICE' ? entry.description
      : entry?.status === 'PAID' ? 'Lançamento quitado'
      : entry?.status === 'CANCELED' ? 'Lançamento cancelado' : `Editar ${noun}`

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>{title}</h1>
        <Link to={listPathFor(direction)}>Voltar para a lista</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && entry?.sourceType === 'INVOICE' && <InvoiceEntryNotice entry={entry} />}
      {state.status === 'ready' && entry?.sourceType !== 'INVOICE' && (
        <EntryForm key={entry?.id ?? 'novo'} initial={entry} accounts={state.data[0]} categories={state.data[1]}
          initialDirection={direction} scheduleApi={scheduleApi} />
      )}
    </div>
  )
}

/** O lançamento da fatura acompanha as compras do cartão e não é editado nem cancelado à mão (decisão 77). */
function InvoiceEntryNotice({ entry }: { entry: ScheduledEntry }) {
  return (
    <section className={`${ui.card} ${ui.empty}`}>
      <p className={ui.muted}>Este lançamento é a fatura do cartão e acompanha as compras.</p>
      {entry.creditCardId && (
        <Link to={`/cartoes/${entry.creditCardId}/faturas/${entry.dueDate.slice(0, 7)}`} className={ui.primary}>
          Ver fatura
        </Link>
      )}
    </section>
  )
}

interface EntryFormProps {
  initial: ScheduledEntry | null
  accounts: Account[]
  categories: Category[]
  initialDirection: EntryDirection
  scheduleApi: ScheduleApi
}

function EntryForm({ initial, accounts, categories, initialDirection, scheduleApi }: EntryFormProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { activeTenant } = useAuth()
  const timeZone = activeTenant?.timezone
  const today = todayIn(timeZone)

  const [direction, setDirection] = useState<EntryDirection>(initial?.direction ?? initialDirection)
  const [description, setDescription] = useState(initial?.description ?? '')
  const [amount, setAmount] = useState(initial ? formatMoneyInput(initial.amount) : '')
  const [dueDate, setDueDate] = useState(initial?.dueDate ?? today)
  const [categoryId, setCategoryId] = useState(initial?.categoryId ?? '')
  const [accountId, setAccountId] = useState(initial?.accountId ?? '')
  const [issueDate, setIssueDate] = useState(initial?.issueDate ?? '')
  const [notes, setNotes] = useState(initial?.notes ?? '')
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)
  const submitting = useRef(false)

  const readOnly = initial !== null && !isOpen(initial.status)
  const categoryType = direction === 'OUT' ? 'EXPENSE' : 'INCOME'
  const categoryOptions = categories.filter((category) =>
    category.type === categoryType && (category.active || category.id === initial?.categoryId))
  const accountOptions = accounts.filter((account) => account.active || account.id === initial?.accountId)

  function showError(error: unknown) {
    const errors = fieldErrorsOf(error)
    setFieldErrors(errors)
    setFormError(Object.keys(errors).length > 0 ? null : toFormError(error))
  }

  function changeDirection(next: EntryDirection) {
    if (next !== direction) setCategoryId('')
    setDirection(next)
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    // O ref barra o segundo envio antes de o botão ser desabilitado na tela.
    if (submitting.current) return
    const errors: Record<string, string> = {}
    const parsed = parseMoneyInput(amount)
    if (!description.trim()) errors.description = 'Informe a descrição.'
    if (!amount.trim()) errors.amount = 'Informe o valor.'
    else if (parsed === null) errors.amount = 'Valor inválido. Use o formato 1.234,56.'
    else if (parsed.startsWith('-') || parsed === '0.00') errors.amount = 'O valor deve ser maior que zero.'
    if (!dueDate) errors.dueDate = 'Informe o vencimento.'
    if (!categoryId) errors.categoryId = 'Escolha a categoria.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0 || parsed === null) return

    const input: EntryInput = {
      direction,
      description: description.trim(),
      amount: parsed,
      dueDate,
      issueDate: issueDate || null,
      categoryId,
      accountId: accountId || null,
      notes: notes.trim() || null,
    }
    submitting.current = true
    setSaving(true)
    try {
      if (initial) {
        await scheduleApi.updateEntry(initial.id, input)
      } else {
        await scheduleApi.createEntry(input)
      }
      navigate(listPathFor(direction))
    } catch (error) {
      showError(error)
      submitting.current = false
      setSaving(false)
    }
  }

  return (
    <section className={ui.card}>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {initial?.status === 'CANCELED' && initial.canceledAt && (
          <div className={ui.notice}>
            <p className={ui.muted}>
              Cancelado em {formatInstantDate(initial.canceledAt, timeZone)}. Motivo: {initial.cancelReason}
            </p>
          </div>
        )}
        {initial && <EntryOrigin entry={initial} />}
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}

        <fieldset className={styles.tabs} disabled={initial !== null}>
          <legend>Direção</legend>
          {(['OUT', 'IN'] as const).map((option) => (
            <label key={option} className={ui.checkbox}>
              <input type="radio" name="direction" value={option} checked={direction === option}
                onChange={() => changeDirection(option)} />
              {DIRECTION_LABELS[option]}
            </label>
          ))}
        </fieldset>

        <FormField label="Descrição" value={description} onChange={(e) => setDescription(e.target.value)} maxLength={255}
          error={fieldErrors.description} disabled={readOnly} autoComplete="off" />
        <FormField label="Valor" value={amount} onChange={(e) => setAmount(e.target.value)} inputMode="decimal"
          placeholder="0,00" error={fieldErrors.amount} disabled={readOnly} autoComplete="off" />
        <FormField label="Vencimento" type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)}
          error={fieldErrors.dueDate} disabled={readOnly} />
        <SelectField label="Categoria" value={categoryId} onChange={(e) => setCategoryId(e.target.value)}
          error={fieldErrors.categoryId} disabled={readOnly}>
          <option value="">Escolha a categoria</option>
          {categoryOptions.map((category) => (
            <option key={category.id} value={category.id}>
              {category.active ? category.name : `${category.name} (arquivada)`}
            </option>
          ))}
        </SelectField>
        <SelectField label="Conta prevista" value={accountId} onChange={(e) => setAccountId(e.target.value)}
          error={fieldErrors.accountId} disabled={readOnly}>
          <option value="">Nenhuma</option>
          {accountOptions.map((account) => (
            <option key={account.id} value={account.id}>
              {account.active ? account.name : `${account.name} (arquivada)`}
            </option>
          ))}
        </SelectField>
        <FormField label="Emissão" type="date" value={issueDate} onChange={(e) => setIssueDate(e.target.value)}
          error={fieldErrors.issueDate} disabled={readOnly} />
        <TextAreaField label="Observações" value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={1000}
          error={fieldErrors.notes} disabled={readOnly} />

        {!readOnly && (
          <div className={ui.actions}>
            <button type="submit" className={ui.primary} disabled={!online || saving}>Salvar</button>
            {initial && (
              <Link to={`/previstos/quitar?ids=${initial.id}`} className={ui.secondary}>
                {SETTLE_VERB[initial.direction].register}
              </Link>
            )}
          </div>
        )}
      </form>

      {initial && <Settlements entry={initial} accounts={accounts} />}
      {initial && !readOnly && <CancelSection entry={initial} scheduleApi={scheduleApi} onError={showError} />}
    </section>
  )
}

/** As quitações do lançamento, o quitado e o que falta (RN-11, RN-16). */
function Settlements({ entry, accounts }: { entry: ScheduledEntry; accounts: Account[] }) {
  const titleId = useId()
  const accountName = (id: string) => accounts.find((account) => account.id === id)?.name ?? 'Conta'
  const settlements = entry.settlements ?? []
  return (
    <section className={ui.infoBlock} aria-labelledby={titleId}>
      <h2 id={titleId} className={ui.subtitle}>Quitações</h2>
      <p className={ui.muted}>
        Quitado: {formatMoney(entry.paidAmount)} · Falta: {formatMoney(entry.remainingAmount)}
      </p>
      {settlements.length === 0 && <p className={ui.muted}>Nenhuma quitação ainda.</p>}
      {settlements.length > 0 && (
        <ul className={styles.list}>
          {settlements.map((settlement) => (
            <li key={settlement.transactionId} className={styles.item}>
              <Link to={`/movimentacoes/${settlement.transactionId}`} className={styles.row}>
                <span className={styles.info}>
                  <span>
                    {formatDate(settlement.date)} · {accountName(settlement.accountId)} · {formatMoney(settlement.amount)}
                  </span>
                  {(settlement.interestAmount !== '0.00' || settlement.discountAmount !== '0.00') && (
                    <span className={styles.meta}>
                      Juros {formatMoney(settlement.interestAmount)} · Desconto {formatMoney(settlement.discountAmount)}
                    </span>
                  )}
                </span>
                {settlement.status === 'CANCELED' && <span className={styles.tag}>Cancelada</span>}
              </Link>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

interface CancelSectionProps {
  entry: ScheduledEntry
  scheduleApi: ScheduleApi
  onError: (error: unknown) => void
}

/** Cancelar com motivo obrigatório; as quitações que já existem continuam valendo (RN-13). */
function CancelSection({ entry, scheduleApi, onError }: CancelSectionProps) {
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
      await scheduleApi.cancelEntry(entry.id, reason.trim())
      navigate(listPathFor(entry.direction))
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
          Cancelar lançamento
        </button>
      </div>
    )
  }
  return (
    <div className={ui.dangerZone} role="group" aria-label="Cancelar lançamento">
      <TextAreaField label="Motivo do cancelamento" value={reason} onChange={(e) => setReason(e.target.value)}
        maxLength={255} error={error} />
      <p className={ui.muted}>O que falta deixa de ser esperado. As quitações que já existem continuam valendo.</p>
      <div className={ui.actions}>
        <button type="button" className={ui.dangerSolid} onClick={confirm} disabled={!online || busy}>
          Confirmar cancelamento
        </button>
        <button type="button" className={ui.secondary} onClick={() => setOpen(false)} disabled={busy}>Voltar</button>
      </div>
    </div>
  )
}
