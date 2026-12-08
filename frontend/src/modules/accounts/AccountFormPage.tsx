import { useCallback, useId, useMemo, useRef, useState, type FormEvent } from 'react'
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
import { formatDate } from '../../services/dates'
import { formatMoney } from '../../services/money'
import type { Account, AccountType } from '../../services/types'
import { openingBalancePath } from '../transactions/transactionTypes'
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

interface AccountFormProps {
  initial: Account | null
  accountApi: AccountApi
}

function AccountForm({ initial, accountApi }: AccountFormProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const [account, setAccount] = useState(initial)
  const [name, setName] = useState(initial?.name ?? '')
  const [type, setType] = useState<AccountType>(initial?.type ?? 'BANK')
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
    if (!name.trim()) errors.name = 'Informe o nome.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0) return

    const input = { name: name.trim(), type }
    setSaving(true)
    try {
      if (account) {
        await accountApi.updateAccount(account.id, input)
        navigate('/contas')
      } else {
        // Conta nova: o próximo passo é dizer quanto ela tem (o saldo inicial), e dá para pular.
        const created = await accountApi.createAccount(input)
        navigate(openingBalancePath(created.id))
      }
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
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={locked}>Salvar</button>
          {archived && (
            <button type="button" className={ui.secondary} onClick={reactivate}
              disabled={!online || reactivating}>Reativar</button>
          )}
        </div>
      </form>

      {account && <OpeningBalanceBlock account={account} />}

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

/**
 * O saldo inicial da conta, que é uma movimentação (RN-03): valor e data com o link para ela, ou o atalho
 * para informá-lo. Conta arquivada não recebe saldo inicial novo.
 */
function OpeningBalanceBlock({ account }: { account: Account }) {
  const titleId = useId()
  const opening = account.openingBalance
  return (
    <section className={ui.infoBlock} aria-labelledby={titleId}>
      <h2 id={titleId} className={ui.subtitle}>Saldo inicial</h2>
      {opening ? (
        <>
          <p className={ui.muted}>{formatMoney(opening.amount)} em {formatDate(opening.date)}</p>
          <Link to={`/movimentacoes/${opening.transactionId}`}>Ver saldo inicial</Link>
        </>
      ) : (
        <>
          <p className={ui.muted}>Não informado.</p>
          {account.active && <Link to={openingBalancePath(account.id)}>Informar saldo inicial</Link>}
        </>
      )}
    </section>
  )
}
