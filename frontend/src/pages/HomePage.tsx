import { useCallback, useMemo } from 'react'
import { Link } from 'react-router'
import { FormAlert } from '../components/FormAlert'
import ui from '../components/ui.module.css'
import { useAuth } from '../contexts/useAuth'
import { useTenantData } from '../hooks/useTenantData'
import { AccountList } from '../modules/accounts/AccountList'
import { createAccountApi } from '../services/accountApi'
import { formatMoney, sumMoney } from '../services/money'
import styles from './HomePage.module.css'

/** Visão geral: saldo total e contas ativas, até o dashboard da fase 6 (docs/architecture.md §10.2). */
export function HomePage() {
  const { user, activeTenant, api } = useAuth()
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const load = useCallback(() => accountApi.listAccounts(), [accountApi])
  const { state } = useTenantData(load)
  const firstName = user?.name.trim().split(/\s+/)[0] ?? ''
  // Cartões ficam fora do saldo total (§12 item 26): a dívida deles aparece nas faturas.
  const active = state.status === 'ready'
    ? state.data.filter((account) => account.active && account.type !== 'CREDIT_CARD')
    : []
  const total = sumMoney(active.map((account) => account.balance))

  return (
    <div className={ui.page}>
      <header className={styles.header}>
        <p className={styles.eyebrow}>{activeTenant?.name}</p>
        <h1 className={styles.title}>Olá, {firstName}</h1>
      </header>

      {!activeTenant && <FormAlert title="Nenhum espaço financeiro" detail="Sua conta não tem um espaço financeiro ativo." />}
      {state.status === 'loading' && activeTenant && <p className={ui.muted} role="status">Carregando contas…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}

      {state.status === 'ready' && active.length === 0 && (
        <section className={`${ui.card} ${ui.empty}`}>
          <p className={ui.muted}>Cadastre suas contas para ver o saldo total aqui.</p>
          <Link to="/contas/nova" className={ui.primary}>Criar primeira conta</Link>
        </section>
      )}

      {state.status === 'ready' && active.length > 0 && (
        <nav className={styles.shortcuts} aria-label="Atalhos">
          <Link to="/movimentacoes/nova?tipo=EXPENSE" className={ui.primary}>Nova despesa</Link>
          <Link to="/movimentacoes/nova?tipo=INCOME" className={ui.secondary}>Nova receita</Link>
          <Link to="/movimentacoes/nova?tipo=TRANSFER" className={ui.secondary}>Transferir</Link>
        </nav>
      )}

      {state.status === 'ready' && active.length > 0 && (
        <div className={styles.grid}>
          <section className={ui.card}>
            <p className={ui.total}>
              <span className={ui.totalLabel}>Saldo total</span>
              <span className={total.startsWith('-') ? `${ui.totalValue} ${ui.negative}` : ui.totalValue}>
                {formatMoney(total)}
              </span>
            </p>
          </section>
          <section className={ui.card}>
            <div className={ui.headerRow}>
              <h2 className={styles.cardTitle}>Contas</h2>
              <Link to="/contas">Ver todas</Link>
            </div>
            <AccountList accounts={active} />
          </section>
        </div>
      )}
    </div>
  )
}
