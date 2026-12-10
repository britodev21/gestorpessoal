import { useCallback, useId, useMemo, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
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
import { formatDate } from '../../services/dates'
import { createInstallmentApi, type InstallmentApi } from '../../services/installmentApi'
import { formatMoney, parseMoneyInput } from '../../services/money'
import type { Account, Category, InstallmentPlanInput } from '../../services/types'
import { MAX_INSTALLMENTS, splitInstallments, type SplitMode } from './installmentSplit'
import styles from './Schedule.module.css'

/** Quantas parcelas a prévia mostra antes de resumir o resto. */
const PREVIEW_ROWS = 12
const TOO_SMALL = 'Cada parcela ficaria abaixo de R$ 0,01.'

/** Novo parcelamento de boleto ou carnê, com a prévia das parcelas (architecture.md §10.5, RN-30 a RN-34). */
export function InstallmentPlanFormPage() {
  const { api } = useAuth()
  const installmentApi = useMemo(() => createInstallmentApi(api), [api])
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([accountApi.listAccounts(), categoryApi.listCategories()]),
    [accountApi, categoryApi])
  const { state } = useTenantData(load)

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Novo parcelamento</h1>
        <Link to="/previstos/parcelamentos">Voltar para a lista</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <PlanForm accounts={state.data[0]} categories={state.data[1]} installmentApi={installmentApi} />
      )}
    </div>
  )
}

interface PlanFormProps {
  accounts: Account[]
  categories: Category[]
  installmentApi: InstallmentApi
}

function PlanForm({ accounts, categories, installmentApi }: PlanFormProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const [description, setDescription] = useState('')
  const [mode, setMode] = useState<SplitMode>('total')
  const [amount, setAmount] = useState('')
  const [count, setCount] = useState('')
  const [firstDueDate, setFirstDueDate] = useState('')
  const [categoryId, setCategoryId] = useState('')
  const [accountId, setAccountId] = useState('')
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)
  const submitting = useRef(false)

  // Parcelamento é sempre a pagar (RN-37): só categorias de despesa.
  const categoryOptions = categories.filter((category) => category.type === 'EXPENSE' && category.active)
  const accountOptions = accounts.filter((account) => account.active)
  const parsed = parseMoneyInput(amount)
  const installmentCount = Number(count)
  const validCount = count.trim() !== '' && Number.isInteger(installmentCount) && installmentCount >= 1
    && installmentCount <= MAX_INSTALLMENTS
  const positive = parsed !== null && !parsed.startsWith('-') && parsed !== '0.00'
  const split = positive && validCount && firstDueDate
    ? splitInstallments(mode, parsed, installmentCount, firstDueDate) : undefined
  const amountError = fieldErrors.amount ?? fieldErrors.totalAmount ?? fieldErrors.installmentAmount

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (submitting.current) return
    const errors: Record<string, string> = {}
    if (!description.trim()) errors.description = 'Informe a descrição.'
    if (!amount.trim()) errors.amount = 'Informe o valor.'
    else if (parsed === null) errors.amount = 'Valor inválido. Use o formato 1.234,56.'
    else if (!positive) errors.amount = 'O valor deve ser maior que zero.'
    else if (split === null) errors.amount = TOO_SMALL
    if (!count.trim()) errors.installmentCount = 'Informe o número de parcelas.'
    else if (!validCount) errors.installmentCount = 'Use de 1 a 480 parcelas.'
    if (!firstDueDate) errors.firstDueDate = 'Informe o primeiro vencimento.'
    if (!categoryId) errors.categoryId = 'Escolha a categoria.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0 || parsed === null) return

    const input: InstallmentPlanInput = {
      description: description.trim(),
      totalAmount: mode === 'total' ? parsed : null,
      installmentAmount: mode === 'installment' ? parsed : null,
      installmentCount,
      firstDueDate,
      categoryId,
      accountId: accountId || null,
    }
    submitting.current = true
    setSaving(true)
    try {
      const plan = await installmentApi.create(input)
      navigate(`/previstos/parcelamentos/${plan.id}`)
    } catch (error) {
      const errorsFromServer = fieldErrorsOf(error)
      setFieldErrors(errorsFromServer)
      setFormError(Object.keys(errorsFromServer).length > 0 ? null : toFormError(error))
      submitting.current = false
      setSaving(false)
    }
  }

  return (
    <section className={ui.card}>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}

        <FormField label="Descrição" value={description} onChange={(e) => setDescription(e.target.value)}
          maxLength={240} error={fieldErrors.description} autoComplete="off" placeholder="Ex.: Geladeira" />
        <fieldset className={styles.tabs}>
          <legend>Informar</legend>
          <label className={ui.checkbox}>
            <input type="radio" name="mode" value="total" checked={mode === 'total'} onChange={() => setMode('total')} />
            Valor total
          </label>
          <label className={ui.checkbox}>
            <input type="radio" name="mode" value="installment" checked={mode === 'installment'}
              onChange={() => setMode('installment')} />
            Valor da parcela
          </label>
        </fieldset>
        <div className={styles.extras}>
          <FormField label="Valor" value={amount} onChange={(e) => setAmount(e.target.value)} inputMode="decimal"
            placeholder="0,00" error={amountError} autoComplete="off" />
          <FormField label="Parcelas" type="number" inputMode="numeric" min={1} max={MAX_INSTALLMENTS} value={count}
            onChange={(e) => setCount(e.target.value)} error={fieldErrors.installmentCount} />
        </div>
        <FormField label="Primeiro vencimento" type="date" value={firstDueDate}
          onChange={(e) => setFirstDueDate(e.target.value)} error={fieldErrors.firstDueDate} />
        <SelectField label="Categoria" value={categoryId} onChange={(e) => setCategoryId(e.target.value)}
          error={fieldErrors.categoryId}>
          <option value="">Escolha a categoria</option>
          {categoryOptions.map((category) => <option key={category.id} value={category.id}>{category.name}</option>)}
        </SelectField>
        <SelectField label="Conta prevista" value={accountId} onChange={(e) => setAccountId(e.target.value)}
          error={fieldErrors.accountId}>
          <option value="">Nenhuma</option>
          {accountOptions.map((account) => <option key={account.id} value={account.id}>{account.name}</option>)}
        </SelectField>

        <Preview split={split} />

        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={!online || saving}>Criar parcelamento</button>
        </div>
      </form>
    </section>
  )
}

/**
 * As parcelas que o servidor vai gravar, calculadas com as mesmas regras (§12 item 69). {@code undefined}: falta
 * informar algo; {@code null}: a parcela ficaria abaixo de R$ 0,01.
 */
function Preview({ split }: { split: ReturnType<typeof splitInstallments> | undefined }) {
  const titleId = useId()
  const shown = split ? split.parts.slice(0, PREVIEW_ROWS) : []
  const rest = split ? split.parts.slice(PREVIEW_ROWS) : []
  return (
    <section className={styles.preview} aria-labelledby={titleId}>
      <h2 id={titleId} className={styles.previewTitle}>Prévia das parcelas</h2>
      {split === undefined && (
        <p className={ui.muted}>Informe o valor, as parcelas e o primeiro vencimento para ver as parcelas.</p>
      )}
      {split === null && <p className={ui.muted}>Não dá para dividir: cada parcela ficaria com menos de 1 centavo.</p>}
      {split && (
        <>
          <ol className={styles.parts}>
            {shown.map((part) => (
              <li key={part.number} className={styles.part}>
                <span className={styles.partNumber}>{part.number}</span>
                <span>{formatDate(part.dueDate)}</span>
                <span className={styles.amount}>{formatMoney(part.amount)}</span>
              </li>
            ))}
          </ol>
          {rest.length > 0 && (
            <p className={ui.muted}>
              e mais {rest.length} {rest.length === 1 ? 'parcela' : 'parcelas'} até {formatDate(rest.at(-1)!.dueDate)}
            </p>
          )}
          <p className={styles.previewTotal}>Total {formatMoney(split.total)}</p>
        </>
      )}
    </section>
  )
}
