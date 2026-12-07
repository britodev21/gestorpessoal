import { useCallback, useMemo, useRef, useState } from 'react'
import { Link } from 'react-router'
import { toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createAccountApi } from '../../services/accountApi'
import { formatMoney, sumMoney } from '../../services/money'
import { AccountList } from './AccountList'
import styles from './Accounts.module.css'

export function AccountsPage() {
  const { api } = useAuth()
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const online = useOnlineStatus()
  const load = useCallback(() => accountApi.listAccounts(), [accountApi])
  const { state, reload } = useTenantData(load)
  const [actionError, setActionError] = useState<FormError | null>(null)

  // Uma reativação por vez: o ref barra o segundo clique antes de o botão ser desabilitado na tela.
  const reactivating = useRef(false)
  const [pendingId, setPendingId] = useState<string | null>(null)

  async function reactivate(id: string) {
    if (reactivating.current) return
    reactivating.current = true
    setPendingId(id)
    setActionError(null)
    try {
      await accountApi.reactivateAccount(id)
      reload()
    } catch (error) {
      setActionError(toFormError(error))
    } finally {
      reactivating.current = false
      setPendingId(null)
    }
  }

  const accounts = state.status === 'ready' ? state.data : []
  const active = accounts.filter((account) => account.active)
  const archived = accounts.filter((account) => !account.active)
  const total = sumMoney(active.map((account) => account.balance))

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Contas</h1>
        <Link to="/contas/nova" className={ui.primary}>Nova conta</Link>
      </header>

      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando contas…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {actionError && <FormAlert title={actionError.title} detail={actionError.detail} />}

      {state.status === 'ready' && accounts.length === 0 && (
        <section className={`${ui.card} ${ui.empty}`}>
          <p className={ui.muted}>Você ainda não tem contas.</p>
          <Link to="/contas/nova" className={ui.primary}>Criar primeira conta</Link>
        </section>
      )}

      {state.status === 'ready' && accounts.length > 0 && (
        <>
          <section className={ui.card}>
            <p className={ui.total}>
              <span className={ui.totalLabel}>Saldo total</span>
              <span className={total.startsWith('-') ? `${ui.totalValue} ${ui.negative}` : ui.totalValue}>
                {formatMoney(total)}
              </span>
            </p>
          </section>

          {active.length > 0 && (
            <section className={ui.card}>
              <AccountList accounts={active} />
            </section>
          )}

          {archived.length > 0 && (
            <details className={`${ui.card} ${ui.archived}`}>
              <summary>Arquivadas ({archived.length})</summary>
              <ul className={styles.list} aria-label="Contas arquivadas">
                {archived.map((account) => (
                  <li key={account.id} className={styles.archivedRow}>
                    <Link to={`/contas/${account.id}`}>{account.name}</Link>
                    <button
                      type="button"
                      className={ui.secondary}
                      aria-label={`Reativar ${account.name}`}
                      onClick={() => reactivate(account.id)}
                      disabled={!online || pendingId !== null}
                    >
                      Reativar
                    </button>
                  </li>
                ))}
              </ul>
            </details>
          )}
        </>
      )}
    </div>
  )
}
