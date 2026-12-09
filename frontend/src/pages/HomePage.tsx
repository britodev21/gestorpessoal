import { TriangleAlert } from 'lucide-react'
import { useCallback, useMemo } from 'react'
import { Link } from 'react-router'
import { FormAlert } from '../components/FormAlert'
import ui from '../components/ui.module.css'
import { useAuth } from '../contexts/useAuth'
import { useTenantData } from '../hooks/useTenantData'
import { AccountList } from '../modules/accounts/AccountList'
import { CategoryBars } from '../modules/dashboard/CategoryBars'
import { FlowChart } from '../modules/dashboard/FlowChart'
import styles from '../modules/dashboard/Dashboard.module.css'
import { entryPath, statusLabel } from '../modules/schedule/scheduleLabels'
import { createAccountApi } from '../services/accountApi'
import { createCategoryApi } from '../services/categoryApi'
import { createDashboardApi } from '../services/dashboardApi'
import { formatDate, formatMonth } from '../services/dates'
import { formatMoney, toCents } from '../services/money'
import type { Category, Dashboard, ScheduledEntry } from '../services/types'
import homeStyles from './HomePage.module.css'

/** Visão geral: o dashboard do mês atual (docs/architecture.md §10.7, RN-40, RN-42). */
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
  const active = state.status === 'ready'
    ? state.data[0].filter((account) => account.active && account.type !== 'CREDIT_CARD')
    : []

  return (
    <div className={ui.page}>
      <header className={homeStyles.header}>
        <p className={homeStyles.eyebrow}>{activeTenant?.name}</p>
        <h1 className={homeStyles.title}>Olá, {firstName}</h1>
        {state.status === 'ready' && <p className={ui.muted}>{formatMonth(state.data[1].month)}</p>}
      </header>

      {!activeTenant && <FormAlert title="Nenhum espaço financeiro" detail="Sua conta não tem um espaço financeiro ativo." />}
      {state.status === 'loading' && activeTenant && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}

      {state.status === 'ready' && active.length === 0 && (
        <section className={`${ui.card} ${ui.empty}`}>
          <p className={ui.muted}>Cadastre suas contas para ver o saldo total aqui.</p>
          <Link to="/contas/nova" className={ui.primary}>Criar primeira conta</Link>
        </section>
      )}

      {state.status === 'ready' && active.length > 0 && (
        <>
          <nav className={homeStyles.shortcuts} aria-label="Atalhos">
            <Link to="/movimentacoes/nova?tipo=EXPENSE" className={ui.primary}>Nova despesa</Link>
            <Link to="/movimentacoes/nova?tipo=INCOME" className={ui.secondary}>Nova receita</Link>
            <Link to="/movimentacoes/nova?tipo=TRANSFER" className={ui.secondary}>Transferir</Link>
          </nav>
          <Overview dashboard={state.data[1]} categories={state.data[2]} />
          <section className={ui.card}>
            <div className={styles.blockHeader}>
              <h2 className={styles.blockTitle}>Contas</h2>
              <Link to="/contas">Ver todas</Link>
            </div>
            <AccountList accounts={active} />
          </section>
        </>
      )}
    </div>
  )
}

function Overview({ dashboard, categories }: { dashboard: Dashboard; categories: Category[] }) {
  return (
    <>
      <section className={styles.kpis} aria-label="Resumo do mês">
        <Kpi label="Saldo nas contas" value={dashboard.balance} primary />
        <Kpi label="Faturas em aberto" value={dashboard.openInvoices} />
        <Kpi label="Receitas do mês" value={dashboard.income} />
        <Kpi label="Despesas do mês" value={dashboard.expense} />
      </section>
      <OverdueStrip dashboard={dashboard} />
      <div className={styles.blocks}>
        <NextDays dashboard={dashboard} />
        <Upcoming entries={dashboard.upcoming} categories={categories} />
        <section className={ui.card} aria-labelledby="fluxo">
          <div className={styles.blockHeader}>
            <h2 id="fluxo" className={styles.blockTitle}>Fluxo dos últimos 6 meses</h2>
          </div>
          <FlowChart flow={dashboard.monthlyFlow} />
        </section>
        <section className={ui.card} aria-labelledby="categorias">
          <div className={styles.blockHeader}>
            <h2 id="categorias" className={styles.blockTitle}>Despesas do mês por categoria</h2>
          </div>
          <CategoryBars items={dashboard.expensesByCategory} categories={categories} />
        </section>
      </div>
    </>
  )
}

function Kpi({ label, value, primary = false }: { label: string; value: string; primary?: boolean }) {
  return (
    <p className={primary ? `${styles.kpi} ${styles.kpiPrimary}` : styles.kpi}>
      <span className={styles.kpiLabel}>{label}</span>
      <span className={styles.kpiValue}>{formatMoney(value)}</span>
    </p>
  )
}

/** "2 atrasados · R$ 180,00 a pagar", só quando há algum; leva à lista de atrasados da direção. */
function OverdueStrip({ dashboard }: { dashboard: Dashboard }) {
  const { payable, receivable } = dashboard.overdue
  const count = payable.count + receivable.count
  if (count === 0) return null
  const parts = [`${count} ${count === 1 ? 'atrasado' : 'atrasados'}`]
  if (payable.count > 0) parts.push(`${formatMoney(payable.amount)} a pagar`)
  if (receivable.count > 0) parts.push(`${formatMoney(receivable.amount)} a receber`)
  const to = payable.count > 0 ? '/previstos?situacao=atrasados' : '/previstos?direcao=IN&situacao=atrasados'
  return (
    <Link to={to} className={styles.alert}>
      <TriangleAlert size={18} aria-hidden="true" />
      <span>{parts.join(' · ')}</span>
    </Link>
  )
}

/** A pagar e a receber nos próximos 7 e 30 dias, e o saldo previsto no fim do mês (RN-42). */
function NextDays({ dashboard }: { dashboard: Dashboard }) {
  const cell = (value: string) => (toCents(value) === 0n ? '—' : formatMoney(value))
  return (
    <section className={ui.card} aria-labelledby="proximos-dias">
      <div className={styles.blockHeader}>
        <h2 id="proximos-dias" className={styles.blockTitle}>Próximos dias</h2>
      </div>
      <table className={styles.next}>
        <thead>
          <tr>
            <th scope="col"><span className="visually-hidden">Direção</span></th>
            <th scope="col">7 dias</th>
            <th scope="col">30 dias</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <th scope="row">A pagar</th>
            <td>{cell(dashboard.next7.payable)}</td>
            <td>{cell(dashboard.next30.payable)}</td>
          </tr>
          <tr>
            <th scope="row">A receber</th>
            <td>{cell(dashboard.next7.receivable)}</td>
            <td>{cell(dashboard.next30.receivable)}</td>
          </tr>
        </tbody>
      </table>
      <p className={styles.projected}>
        <span>Saldo previsto em {formatDate(dashboard.projectedDate).slice(0, 5)}</span>
        <span className={styles.projectedValue}>{formatMoney(dashboard.projectedBalance)}</span>
      </p>
    </section>
  )
}

/** Os próximos lançamentos em aberto, atrasados primeiro (§12 item 90). */
function Upcoming({ entries, categories }: { entries: ScheduledEntry[]; categories: Category[] }) {
  return (
    <section className={ui.card} aria-labelledby="proximos-lancamentos">
      <div className={styles.blockHeader}>
        <h2 id="proximos-lancamentos" className={styles.blockTitle}>Próximos lançamentos</h2>
        <Link to="/previstos/agenda">Ver agenda</Link>
      </div>
      {entries.length === 0 ? <p className={ui.muted}>Nada em aberto.</p> : (
        <ul className={styles.list}>
          {entries.map((entry) => {
            const category = categories.find((option) => option.id === entry.categoryId)
            return (
              <li key={entry.id}>
                <Link to={entryPath(entry)} className={styles.row}>
                  <span className={styles.rowTitle}>{entry.description}</span>
                  <span className={entry.direction === 'IN' ? `${styles.amount} ${styles.income}` : styles.amount}>
                    {formatMoney(entry.remainingAmount)}
                  </span>
                  <span className={styles.rowMeta}>
                    Vence {formatDate(entry.dueDate)}
                    {category ? ` · ${category.name}` : entry.sourceType === 'INVOICE' ? ' · Fatura do cartão' : ''}
                  </span>
                  <span className={entry.status === 'OVERDUE' ? `${styles.tag} ${styles.tagAlert}` : styles.tag}>
                    {statusLabel(entry.status, entry.direction)}
                  </span>
                </Link>
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}
