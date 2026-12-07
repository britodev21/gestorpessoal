import { useCallback, useMemo, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { ConfirmAction } from '../../components/ConfirmAction'
import { FormAlert } from '../../components/FormAlert'
import { FormField } from '../../components/FormField'
import { SelectField } from '../../components/SelectField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createAccountApi, type AccountApi } from '../../services/accountApi'
import { todayIn } from '../../services/dates'
import { formatMoneyInput, parseMoneyInput } from '../../services/money'
import type { Account, AccountType } from '../../services/types'
import { ACCOUNT_TYPES } from './accountTypes'

/** /contas/nova e /contas/:id. */
export function AccountFormPage() {
  const { id } = useParams()
  const { api } = useAuth()
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const load = useCallback(() => (id ? accountApi.getAccount(id) : Promise.resolve(null)), [accountApi, id])
  const { state } = useTenantData(load)

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>{id ? 'Editar conta' : 'Nova conta'}</h1>
        <Link to="/contas">Voltar para contas</Link>
      </header>
      {id && <Link to={`/movimentacoes?conta=${id}`}>Ver movimentações</Link>}
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <AccountForm key={state.data?.id ?? 'nova'} initial={state.data} accountApi={accountApi} />
      )}
    </div>
  )
}

/** Aplica a opção "Saldo negativo"; um valor digitado com "-" continua negativo. */
function withSign(amount: string | null, negative: boolean): string | null {
  if (amount === null || !negative || amount.startsWith('-') || amount === '0.00') return amount
  return `-${amount}`
}

interface AccountFormProps {
  initial: Account | null
  accountApi: AccountApi
}

function AccountForm({ initial, accountApi }: AccountFormProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { activeTenant } = useAuth()
  const today = todayIn(activeTenant?.timezone)
  const [account, setAccount] = useState(initial)
  const [name, setName] = useState(initial?.name ?? '')
  const [type, setType] = useState<AccountType>(initial?.type ?? 'BANK')
  // O teclado numérico do celular não tem sinal de menos: o valor é digitado sem sinal e o sinal vem da opção.
  const [initialBalance, setInitialBalance] = useState(
    initial ? formatMoneyInput(initial.initialBalance.replace(/^-/, '')) : '0,00')
  const [negative, setNegative] = useState(initial?.initialBalance.startsWith('-') ?? false)
  const [initialBalanceDate, setInitialBalanceDate] = useState(initial?.initialBalanceDate ?? today)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)
  const reactivatingRef = useRef(false)
  const [reactivating, setReactivating] = useState(false)
  const archived = account !== null && !account.active
  const locked = archived || !online || saving

  function showError(error: unknown) {
    const errors = fieldErrorsOf(error)
    setFieldErrors(errors)
    setFormError(Object.keys(errors).length > 0 ? null : toFormError(error))
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const errors: Record<string, string> = {}
    const amount = withSign(parseMoneyInput(initialBalance), negative)
    if (!name.trim()) errors.name = 'Informe o nome.'
    if (amount === null) errors.initialBalance = 'Valor inválido. Use o formato 1.234,56.'
    if (!initialBalanceDate) errors.initialBalanceDate = 'Informe a data do saldo.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0 || amount === null) return

    const input = { name: name.trim(), type, initialBalance: amount, initialBalanceDate }
    setSaving(true)
    try {
      if (account) {
        await accountApi.updateAccount(account.id, input)
      } else {
        await accountApi.createAccount(input)
      }
      navigate('/contas')
    } catch (error) {
      showError(error)
      setSaving(false)
    }
  }

  async function archive() {
    if (!account) return
    try {
      await accountApi.archiveAccount(account.id)
      navigate('/contas')
    } catch (error) {
      showError(error)
    }
  }

  async function remove() {
    if (!account) return
    try {
      await accountApi.deleteAccount(account.id)
      navigate('/contas')
    } catch (error) {
      showError(error)
    }
  }

  async function reactivate() {
    // O ref barra o segundo clique antes de o botão ser desabilitado na tela.
    if (!account || reactivatingRef.current) return
    reactivatingRef.current = true
    setReactivating(true)
    try {
      setAccount(await accountApi.reactivateAccount(account.id))
      setFormError(null)
    } catch (error) {
      showError(error)
    } finally {
      reactivatingRef.current = false
      setReactivating(false)
    }
  }

  return (
    <section className={ui.card}>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {archived && (
          <div className={ui.notice}>
            <p className={ui.muted}>Conta arquivada. Reative para editar.</p>
          </div>
        )}
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}

        <FormField label="Nome" value={name} onChange={(e) => setName(e.target.value)} maxLength={100}
          error={fieldErrors.name} disabled={archived} autoComplete="off" />
        <SelectField label="Tipo" value={type} onChange={(e) => setType(e.target.value as AccountType)}
          error={fieldErrors.type} disabled={archived}>
          {ACCOUNT_TYPES.map((option) => <option key={option.type} value={option.type}>{option.label}</option>)}
        </SelectField>
        <FormField label="Saldo inicial" value={initialBalance} onChange={(e) => setInitialBalance(e.target.value)}
          inputMode="decimal" error={fieldErrors.initialBalance} disabled={archived} autoComplete="off" />
        <label className={ui.checkbox}>
          <input type="checkbox" checked={negative} onChange={(e) => setNegative(e.target.checked)} disabled={archived} />
          Saldo negativo
        </label>
        <FormField label="Saldo em" type="date" value={initialBalanceDate} max={today}
          onChange={(e) => setInitialBalanceDate(e.target.value)} error={fieldErrors.initialBalanceDate}
          disabled={archived} />

        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={locked}>Salvar</button>
          {archived && (
            <button type="button" className={ui.secondary} onClick={reactivate}
              disabled={!online || reactivating}>Reativar</button>
          )}
        </div>
      </form>

      {account && (
        <div className={`${ui.actions} ${ui.dangerZone}`}>
          {!archived && (
            <ConfirmAction label="Arquivar" confirmLabel="Confirmar arquivamento"
              message={`Arquivar a conta ${account.name}?`} onConfirm={archive} disabled={!online} />
          )}
          <ConfirmAction label="Excluir" confirmLabel="Excluir definitivamente"
            message={`Excluir a conta ${account.name}? Essa ação não pode ser desfeita.`} onConfirm={remove}
            disabled={!online} />
        </div>
      )}
    </section>
  )
}
