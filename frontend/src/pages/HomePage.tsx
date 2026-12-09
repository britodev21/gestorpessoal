import { Plus } from 'lucide-react'
import { useCallback, useMemo } from 'react'
import { Link } from 'react-router'
import { FormAlert } from '../components/FormAlert'
import ui from '../components/ui.module.css'
import { useAuth } from '../contexts/useAuth'
import { useTenantData } from '../hooks/useTenantData'
import { OverviewCards } from '../modules/dashboard/OverviewCards'
import { createAccountApi } from '../services/accountApi'
import { createCategoryApi } from '../services/categoryApi'
import { createDashboardApi } from '../services/dashboardApi'
import { formatMonth } from '../services/dates'
import styles from './HomePage.module.css'

/** Visão geral do mês atual no formato do Wise (docs/architecture.md §10.7 e §10.8, RN-40, RN-42). */
export function HomePage() {
  const { user, activeTenant, api } = useAuth()
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const dashboardApi = useMemo(() => createDashboardApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([accountApi.listAccounts(), dashboardApi.getDashboard(),
    categoryApi.listCategories()]), [accountApi, dashboardApi, categoryApi])
  const { state } = useTenantData(load)
  const firstName = user?.name.trim().split(/\s+/)[0] ?? ''
  // Cartões ficam fora das contas da visão geral (§12 item 26): a dívida deles aparece nas faturas.
  const hasAccounts = state.status === 'ready'
    && state.data[0].some((account) => account.active && account.type !== 'CREDIT_CARD')

  return (
    <div className={ui.page}>
      <header className={styles.header}>
        <div className={styles.heading}>
          <h1 className={styles.title}>Olá, {firstName}</h1>
          <p className={styles.subtitle}>
            {activeTenant?.name}
            {state.status === 'ready' && <> · {formatMonth(state.data[1].month)}</>}
          </p>
        </div>
        {hasAccounts && (
          <Link to="/movimentacoes/nova?tipo=EXPENSE" className={`${ui.primary} ${styles.new}`}>
            <Plus size={18} aria-hidden="true" />
            Nova movimentação
          </Link>
        )}
      </header>

      {!activeTenant && <FormAlert title="Nenhum espaço financeiro" detail="Sua conta não tem um espaço financeiro ativo." />}
      {state.status === 'loading' && activeTenant && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}

      {state.status === 'ready' && !hasAccounts && (
        <section className={`${ui.card} ${ui.empty}`}>
          <p className={ui.muted}>Cadastre suas contas para ver o saldo total aqui.</p>
          <Link to="/contas/nova" className={ui.primary}>Criar primeira conta</Link>
        </section>
      )}

      {state.status === 'ready' && hasAccounts && <OverviewCards dashboard={state.data[1]} categories={state.data[2]} />}
    </div>
  )
}
