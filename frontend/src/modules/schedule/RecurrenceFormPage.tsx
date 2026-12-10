import { useCallback, useId, useMemo, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { FormField } from '../../components/FormField'
import { SelectField } from '../../components/SelectField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createAccountApi } from '../../services/accountApi'
import { createCategoryApi } from '../../services/categoryApi'
import { formatDate, todayIn } from '../../services/dates'
import { formatMoney, formatMoneyInput, parseMoneyInput } from '../../services/money'
import { createRecurrenceApi, type RecurrenceApi } from '../../services/recurrenceApi'
import type {
  Account, Category, EntryDirection, Recurrence, RecurrenceFrequency, RecurrenceInput, ScheduledEntry,
} from '../../services/types'
import { describeSchedule, occurrences } from './recurrenceSchedule'
import { DIRECTION_LABELS, FREQUENCIES, directionFromQuery, statusLabel } from './scheduleLabels'
import styles from './Schedule.module.css'

const LIST_PATH = '/previstos/recorrencias'

/** Criar, ver, alterar e encerrar uma recorrência (architecture.md §10.5, RN-20 a RN-26). */
export function RecurrenceFormPage() {
  const { id } = useParams()
  const [searchParams] = useSearchParams()
  const { api } = useAuth()
  const recurrenceApi = useMemo(() => createRecurrenceApi(api), [api])
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([
    accountApi.listAccounts(),
    categoryApi.listCategories(),
    id ? recurrenceApi.get(id) : Promise.resolve(null),
  ]), [accountApi, categoryApi, recurrenceApi, id])
  const { state } = useTenantData(load)
  const rule = state.status === 'ready' ? state.data[2] : null
  const title = !id ? 'Nova recorrência' : rule && !rule.active ? 'Recorrência encerrada' : 'Editar recorrência'

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>{title}</h1>
        <Link to={LIST_PATH}>Voltar para a lista</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <RecurrenceForm key={rule?.id ?? 'nova'} initial={rule} accounts={state.data[0]} categories={state.data[1]}
          initialDirection={directionFromQuery(searchParams.get('direcao'))} recurrenceApi={recurrenceApi} />
      )}
    </div>
  )
}

interface RecurrenceFormProps {
  initial: Recurrence | null
  accounts: Account[]
  categories: Category[]
  initialDirection: EntryDirection
  recurrenceApi: RecurrenceApi
}

function RecurrenceForm({ initial, accounts, categories, initialDirection, recurrenceApi }: RecurrenceFormProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { activeTenant } = useAuth()
  const today = todayIn(activeTenant?.timezone)

  const [direction, setDirection] = useState<EntryDirection>(initial?.direction ?? initialDirection)
  const [description, setDescription] = useState(initial?.description ?? '')
  const [amount, setAmount] = useState(initial ? formatMoneyInput(initial.amount) : '')
  const [categoryId, setCategoryId] = useState(initial?.categoryId ?? '')
  const [accountId, setAccountId] = useState(initial?.accountId ?? '')
  const [frequency, setFrequency] = useState<RecurrenceFrequency>(initial?.frequency ?? 'MONTHLY')
  const [intervalText, setIntervalText] = useState(String(initial?.intervalCount ?? 1))
  const [startDate, setStartDate] = useState(initial?.startDate ?? today)
  const [endDate, setEndDate] = useState(initial?.endDate ?? '')
  const [applyToPending, setApplyToPending] = useState(false)
  const [cancelPendingAfterEnd, setCancelPendingAfterEnd] = useState(false)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)
  const submitting = useRef(false)

  const editing = initial !== null
  const readOnly = initial !== null && !initial.active
  const categoryType = direction === 'OUT' ? 'EXPENSE' : 'INCOME'
  const categoryOptions = categories.filter((category) =>
    category.type === categoryType && (category.active || category.id === initial?.categoryId))
  const accountOptions = accounts.filter((account) => account.active || account.id === initial?.accountId)
  const unit = FREQUENCIES.find((option) => option.value === frequency)?.unit ?? 'meses'
  const intervalCount = Number(intervalText)
  const validInterval = Number.isInteger(intervalCount) && intervalCount >= 1 && intervalCount <= 99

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
    if (!categoryId) errors.categoryId = 'Escolha a categoria.'
    if (!validInterval) errors.intervalCount = 'Use um intervalo de 1 a 99.'
    if (!startDate) errors.startDate = 'Informe o início.'
    if (endDate && startDate && endDate < startDate) errors.endDate = 'O fim não pode ser antes do início.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0 || parsed === null) return

    const input: RecurrenceInput = {
      direction,
      description: description.trim(),
      amount: parsed,
      categoryId,
      accountId: accountId || null,
      frequency,
      intervalCount,
      startDate,
      endDate: endDate || null,
    }
    if (editing) {
      input.applyToPending = applyToPending
      input.cancelPendingAfterEnd = endDate !== '' && cancelPendingAfterEnd
    }
    submitting.current = true
    setSaving(true)
    try {
      if (initial) {
        await recurrenceApi.update(initial.id, input)
      } else {
        await recurrenceApi.create(input)
      }
      navigate(LIST_PATH)
    } catch (error) {
      showError(error)
      submitting.current = false
      setSaving(false)
    }
  }

  return (
    <section className={ui.card}>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}

        <fieldset className={styles.tabs} disabled={editing}>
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

        {!editing && (
          <div className={styles.extras}>
            <SelectField label="Frequência" value={frequency}
              onChange={(e) => setFrequency(e.target.value as RecurrenceFrequency)} error={fieldErrors.frequency}>
              {FREQUENCIES.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
            </SelectField>
            <FormField label={`A cada quantos ${unit}`} type="number" inputMode="numeric" min={1} max={99}
              value={intervalText} onChange={(e) => setIntervalText(e.target.value)} error={fieldErrors.intervalCount} />
          </div>
        )}
        <div className={styles.extras}>
          {!editing && (
            <FormField label="Início" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)}
              error={fieldErrors.startDate} />
          )}
          <FormField label="Fim (opcional)" type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)}
            error={fieldErrors.endDate} disabled={readOnly} />
        </div>

        <SchedulePreview initial={initial} frequency={frequency} intervalCount={validInterval ? intervalCount : null}
          startDate={startDate} endDate={endDate} today={today} />
        {!editing && startDate && startDate < today && (
          <p className={ui.notice}>
            As datas antes de hoje não são geradas. Se alguma ainda está em aberto, cadastre-a como lançamento.
          </p>
        )}

        {editing && !readOnly && (
          <div className={styles.options}>
            <label className={ui.checkbox}>
              <input type="checkbox" checked={applyToPending} onChange={(e) => setApplyToPending(e.target.checked)} />
              Aplicar também aos lançamentos pendentes a partir de hoje
            </label>
            {endDate && (
              <label className={ui.checkbox}>
                <input type="checkbox" checked={cancelPendingAfterEnd}
                  onChange={(e) => setCancelPendingAfterEnd(e.target.checked)} />
                Cancelar os lançamentos pendentes depois do novo fim
              </label>
            )}
          </div>
        )}

        {!readOnly && (
          <div className={ui.actions}>
            <button type="submit" className={ui.primary} disabled={!online || saving}>Salvar</button>
          </div>
        )}
      </form>

      {initial && <GeneratedEntries entries={initial.entries ?? []} />}
      {initial && !readOnly && <EndSection rule={initial} recurrenceApi={recurrenceApi} onError={showError} />}
    </section>
  )
}

interface SchedulePreviewProps {
  initial: Recurrence | null
  frequency: RecurrenceFrequency
  intervalCount: number | null
  startDate: string
  endDate: string
  today: string
}

/**
 * A agenda em palavras e as próximas 3 datas (§12 item 65), calculadas com as regras do servidor. Na edição,
 * a agenda não muda (RN-25): mostra desde quando vale e a próxima ainda não gerada.
 */
function SchedulePreview({ initial, frequency, intervalCount, startDate, endDate, today }: SchedulePreviewProps) {
  const sentence = intervalCount !== null && startDate ? describeSchedule(frequency, intervalCount, startDate) : null
  let detail: string
  if (initial) {
    detail = `${DIRECTION_LABELS[initial.direction]} · desde ${formatDate(initial.startDate)}`
      + (initial.nextOccurrence ? ` · próxima a gerar: ${formatDate(initial.nextOccurrence)}` : ' · sem próximas')
  } else if (sentence === null) {
    detail = 'Informe a frequência, o intervalo e o início para ver as datas.'
  } else {
    const dates = occurrences({ frequency, intervalCount: intervalCount!, startDate, endDate: endDate || null },
      startDate > today ? startDate : today, 3)
    detail = dates.length > 0 ? `Próximas: ${dates.map(formatDate).join(', ')}` : 'Nenhuma data entre hoje e o fim.'
  }
  return (
    <section className={styles.preview} aria-label="Prévia da agenda">
      {sentence && <p className={styles.previewTitle}>{sentence}</p>}
      <p className={ui.muted}>{detail}</p>
    </section>
  )
}

/** Os lançamentos que a regra já gerou, com link para cada um. */
function GeneratedEntries({ entries }: { entries: ScheduledEntry[] }) {
  const titleId = useId()
  return (
    <section className={ui.infoBlock} aria-labelledby={titleId}>
      <h2 id={titleId} className={ui.subtitle}>Lançamentos gerados</h2>
      {entries.length === 0 && <p className={ui.muted}>Nenhum lançamento gerado ainda.</p>}
      {entries.length > 0 && (
        <ul className={styles.list} aria-label="Lançamentos gerados">
          {entries.map((entry) => (
            <li key={entry.id} className={styles.item}>
              <Link to={`/previstos/${entry.id}`} className={styles.row}>
                <span className={styles.info}>
                  <span className={styles.description}>{formatDate(entry.dueDate)}</span>
                  <span className={styles.meta}>{entry.description}</span>
                </span>
                <span className={styles.values}>
                  <span className={styles.amount}>{formatMoney(entry.amount)}</span>
                  <span className={entry.status === 'OVERDUE' ? `${styles.tag} ${styles.overdue}` : styles.tag}>
                    {statusLabel(entry.status, entry.direction)}
                  </span>
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

interface EndSectionProps {
  rule: Recurrence
  recurrenceApi: RecurrenceApi
  onError: (error: unknown) => void
}

/** Encerrar a partir de hoje; os pendentes só são cancelados se a pessoa marcar (§12 item 68, RN-26). */
function EndSection({ rule, recurrenceApi, onError }: EndSectionProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const [open, setOpen] = useState(false)
  const [cancelPending, setCancelPending] = useState(false)
  const [busy, setBusy] = useState(false)
  const busyRef = useRef(false)

  async function confirm() {
    if (busyRef.current) return
    busyRef.current = true
    setBusy(true)
    try {
      await recurrenceApi.end(rule.id, cancelPending)
      navigate(LIST_PATH)
    } catch (error) {
      onError(error)
      busyRef.current = false
      setBusy(false)
    }
  }

  if (!open) {
    return (
      <div className={`${ui.actions} ${ui.dangerZone}`}>
        <button type="button" className={ui.danger} onClick={() => setOpen(true)} disabled={!online}>
          Encerrar recorrência
        </button>
      </div>
    )
  }
  return (
    <div className={`${ui.dangerZone} ${styles.section}`} role="group" aria-label="Encerrar recorrência">
      <p className={ui.muted}>
        A recorrência para de gerar lançamentos a partir de hoje. Os já gerados continuam, a não ser que você
        marque a opção abaixo.
      </p>
      <label className={ui.checkbox}>
        <input type="checkbox" checked={cancelPending} onChange={(e) => setCancelPending(e.target.checked)} />
        Cancelar os lançamentos pendentes a partir de hoje
      </label>
      <div className={ui.actions}>
        <button type="button" className={ui.dangerSolid} onClick={confirm} disabled={!online || busy}>
          Confirmar encerramento
        </button>
        <button type="button" className={ui.secondary} onClick={() => setOpen(false)} disabled={busy}>Voltar</button>
      </div>
    </div>
  )
}
