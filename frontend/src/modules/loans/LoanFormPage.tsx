import { useCallback, useMemo, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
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
import { todayIn } from '../../services/dates'
import { createLoanApi } from '../../services/loanApi'
import { formatMoney, parseMoneyInput, toCents } from '../../services/money'
import type { Account, Category, LoanInput, LoanPreview, LoanSystem } from '../../services/types'
import { LOAN_SYSTEMS, rateFraction } from './loanLabels'
import styles from './Loans.module.css'

/** A categoria sugerida para as parcelas (§10.13). */
const DEFAULT_CATEGORY = 'Contas e serviços'

/** /previstos/emprestimos/novo: o contrato com a prévia do cronograma (docs/architecture.md §10.13). */
export function LoanFormPage() {
  const { api } = useAuth()
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([categoryApi.listCategories(), accountApi.listAccounts()]),
    [categoryApi, accountApi])
  const { state } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Novo empréstimo</h1>
        <Link to="/previstos/emprestimos">Voltar para empréstimos</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && <LoanForm categories={state.data[0]} accounts={state.data[1]} />}
    </div>
  )
}

function LoanForm({ categories, accounts }: { categories: Category[]; accounts: Account[] }) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { api, activeTenant } = useAuth()
  const loanApi = useMemo(() => createLoanApi(api), [api])
  const expenseCategories = categories.filter((category) => category.type === 'EXPENSE' && category.active)
  const receivers = accounts.filter((account) => account.active && account.type !== 'CREDIT_CARD')
  const [name, setName] = useState('')
  const [lender, setLender] = useState('')
  const [principal, setPrincipal] = useState('')
  const [system, setSystem] = useState<LoanSystem>('PRICE')
  const [rate, setRate] = useState('')
  const [installmentAmount, setInstallmentAmount] = useState('')
  const [count, setCount] = useState('12')
  const [startDate, setStartDate] = useState(todayIn(activeTenant?.timezone))
  const [firstDueDate, setFirstDueDate] = useState('')
  const [categoryId, setCategoryId] = useState(
    expenseCategories.find((category) => category.name === DEFAULT_CATEGORY)?.id ?? '')
  const [accountId, setAccountId] = useState('')
  const [notes, setNotes] = useState('')
  const [preview, setPreview] = useState<LoanPreview | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [busy, setBusy] = useState(false)
  const fixed = system === 'FIXED'

  /** O contrato do formulário, ou nulo com os erros de preenchimento. */
  function input(): LoanInput | null {
    const errors: Record<string, string> = {}
    const value = principal.trim() ? parseMoneyInput(principal) : null
    const installment = installmentAmount.trim() ? parseMoneyInput(installmentAmount) : null
    const fraction = fixed ? null : rateFraction(rate)
    const installments = Number(count)
    if (!name.trim()) errors.name = 'Informe o nome.'
    if (value === null || toCents(value) <= 0n) errors.principal = 'Informe o valor recebido.'
    if (fixed && (installment === null || toCents(installment) <= 0n)) errors.installmentAmount = 'Informe o valor da parcela.'
    if (!fixed && fraction === null) errors.interestRate = 'Informe a taxa ao mês.'
    if (!Number.isInteger(installments) || installments < 1 || installments > 480) {
      errors.installmentCount = 'Use de 1 a 480 parcelas.'
    }
    if (!firstDueDate) errors.firstDueDate = 'Informe o primeiro vencimento.'
    if (!categoryId) errors.categoryId = 'Escolha a categoria.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0 || value === null) return null
    return {
      name: name.trim(), lender: lender.trim() || null, principal: value, system,
      interestRate: fraction, installmentAmount: fixed ? installment : null, installmentCount: installments,
      startDate, firstDueDate, categoryId, accountId: accountId || null, notes: notes.trim() || null,
    }
  }

  function failed(error: unknown) {
    const errors = fieldErrorsOf(error)
    setFieldErrors(errors)
    setFormError(Object.keys(errors).length > 0 ? null : toFormError(error))
    setBusy(false)
  }

  async function calculate() {
    const loan = input()
    if (!loan) return
    setBusy(true)
    try {
      setPreview(await loanApi.preview(loan))
      setBusy(false)
    } catch (error) {
      failed(error)
    }
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const loan = input()
    if (!loan) return
    setBusy(true)
    try {
      const saved = await loanApi.create(loan)
      navigate(`/previstos/emprestimos/${saved.id}`)
    } catch (error) {
      failed(error)
    }
  }

  const first = preview?.installments[0]
  const last = preview?.installments.at(-1)

  return (
    <section className={ui.card}>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}
        <FormField label="Nome" value={name} onChange={(e) => setName(e.target.value)} maxLength={100}
          placeholder="Financiamento do carro" error={fieldErrors.name} autoComplete="off" />
        <FormField label="Credor (opcional)" value={lender} onChange={(e) => setLender(e.target.value)} maxLength={100}
          placeholder="Banco, financeira ou pessoa" error={fieldErrors.lender} autoComplete="off" />
        <FormField label="Valor recebido" value={principal} onChange={(e) => setPrincipal(e.target.value)}
          inputMode="decimal" placeholder="0,00" error={fieldErrors.principal} autoComplete="off" />
        <SelectField label="Sistema de amortização" value={system} onChange={(e) => setSystem(e.target.value as LoanSystem)}
          error={fieldErrors.system}>
          {LOAN_SYSTEMS.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
        </SelectField>
        {fixed ? (
          <FormField label="Valor da parcela" value={installmentAmount}
            onChange={(e) => setInstallmentAmount(e.target.value)} inputMode="decimal" placeholder="0,00"
            error={fieldErrors.installmentAmount} autoComplete="off" />
        ) : (
          <FormField label="Taxa ao mês (%)" value={rate} onChange={(e) => setRate(e.target.value)} inputMode="decimal"
            placeholder="1,49" error={fieldErrors.interestRate} autoComplete="off" />
        )}
        <div className={styles.pair}>
          <FormField label="Parcelas" value={count} onChange={(e) => setCount(e.target.value)} inputMode="numeric"
            maxLength={3} error={fieldErrors.installmentCount} autoComplete="off" />
          <FormField label="Primeiro vencimento" type="date" value={firstDueDate}
            onChange={(e) => setFirstDueDate(e.target.value)} error={fieldErrors.firstDueDate} />
        </div>
        <FormField label="Data do recebimento" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)}
          error={fieldErrors.startDate} />
        <SelectField label="Categoria" value={categoryId} onChange={(e) => setCategoryId(e.target.value)}
          error={fieldErrors.categoryId}>
          <option value="">Escolha a categoria</option>
          {expenseCategories.map((category) => <option key={category.id} value={category.id}>{category.name}</option>)}
        </SelectField>
        <SelectField label="Conta que recebeu (opcional)" value={accountId} onChange={(e) => setAccountId(e.target.value)}
          error={fieldErrors.accountId}>
          <option value="">Nenhuma (pago direto ao vendedor)</option>
          {receivers.map((account) => <option key={account.id} value={account.id}>{account.name}</option>)}
        </SelectField>
        <p className={styles.hint}>
          Com conta, o dinheiro entra no saldo dela sem contar como receita. As parcelas viram lançamentos a pagar e
          contam como despesa quando pagas.
        </p>
        <TextAreaField label="Observações" value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={1000}
          error={fieldErrors.notes} />

        {preview && first && last && (
          <div className={styles.preview} role="group" aria-label="Prévia do cronograma">
            <p>1ª parcela {formatMoney(first.amount)} · última {formatMoney(last.amount)}</p>
            <p>Total a pagar {formatMoney(preview.totalAmount)} · juros {formatMoney(preview.totalInterest)}</p>
          </div>
        )}

        <div className={ui.actions}>
          <button type="button" className={ui.secondary} onClick={calculate} disabled={!online || busy}>
            Calcular parcelas
          </button>
          <button type="submit" className={ui.primary} disabled={!online || busy}>Salvar</button>
        </div>
      </form>
    </section>
  )
}
