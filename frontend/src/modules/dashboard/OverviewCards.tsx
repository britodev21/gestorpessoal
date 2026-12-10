import {
  ArrowRight, ArrowUpRight, CalendarClock, ChartColumn, CreditCard, type LucideIcon, PieChart, TrendingUp, TriangleAlert,
  Wallet,
} from 'lucide-react'
import { type ReactNode, useId, useState } from 'react'
import { Link } from 'react-router'
import { formatDate } from '../../services/dates'
import { formatMoney, fromCents, toCents } from '../../services/money'
import type { Category, Dashboard } from '../../services/types'
import { CategoryDonut } from './CategoryDonut'
import { FlowChart } from './FlowChart'
import { Money } from './Money'
import { Sparkline } from './Sparkline'
import { type Trend, trend } from './trend'
import styles from './Dashboard.module.css'

type Tone = 'highlight' | 'inverse' | 'art'

/**
 * A visão geral no formato do Wise (§10.8, decisão 96): 6 cartões grandes, cada um com uma ideia e um número grande.
 * 3 colunas no desktop, 2 no tablet e 1 no celular.
 */
export function OverviewCards({ dashboard, categories }: { dashboard: Dashboard; categories: Category[] }) {
  const flow = dashboard.monthlyFlow
  const index = flow.findIndex((month) => month.month === dashboard.month)
  const previous = index > 0 ? flow[index - 1] : undefined

  return (
    <div className={styles.grid}>
      <BalanceCard dashboard={dashboard} />
      <Card title="Despesas do mês" icon={PieChart} tone="highlight" action={<SummaryArrow />}>
        <Headline value={dashboard.expense}>
          <TrendBadge trend={trend(dashboard.expense, previous?.expense, previous?.month)} upIsGood={false} />
        </Headline>
        <div className={styles.bottom}>
          <CategoryDonut items={dashboard.expensesByCategory} categories={categories} />
        </div>
      </Card>
      <NextDaysCard dashboard={dashboard} />
      <Card title="Receitas do mês" icon={TrendingUp} action={<SummaryArrow />}>
        <Headline value={dashboard.income}>
          <TrendBadge trend={trend(dashboard.income, previous?.income, previous?.month)} upIsGood />
        </Headline>
        <div className={styles.bottom}>
          <Sparkline values={flow.map((month) => month.income)} />
        </div>
      </Card>
      <InvoicesCard dashboard={dashboard} />
      <Card title="Fluxo dos últimos 6 meses" icon={ChartColumn} action={<SummaryArrow />}>
        <FlowChart flow={flow} />
      </Card>
    </div>
  )
}

function Card({ title, icon: Icon, tone, action, children }: {
  title: string
  icon: LucideIcon
  tone?: Tone
  action?: ReactNode
  children: ReactNode
}) {
  const id = useId()
  return (
    <section className={tone ? `${styles.card} ${styles[tone]}` : styles.card} aria-labelledby={id}>
      <div className={styles.cardHeader}>
        <span className={styles.chip} aria-hidden="true"><Icon size={18} /></span>
        <h2 id={id} className={styles.cardTitle}>{title}</h2>
        {action && <div className={styles.cardAction}>{action}</div>}
      </div>
      {children}
    </section>
  )
}

/** O número grande do cartão, com o selo logo abaixo (como o "23% | −10%" do Wise). */
function Headline({ value, children }: { value: string; children?: ReactNode }) {
  return (
    <div className={styles.headline}>
      <Money value={value} className={styles.big} />
      {children}
    </div>
  )
}

/** A setinha dos cartões de gráfico, que leva ao Resumo do mês (§10.21, decisão 154). */
function SummaryArrow() {
  return (
    <Link to="/resumo" className={styles.round} aria-label="Ver resumo do mês"><ArrowUpRight size={18} /></Link>
  )
}

/** Receita que sobe é boa e despesa que sobe é ruim (decisão 94); a seta e o texto sempre dizem a direção. */
export function TrendBadge({ trend: value, upIsGood }: { trend: Trend | null; upIsGood: boolean }) {
  if (!value) return null
  const good = value.direction === 'same' ? null : (value.direction === 'up') === upIsGood
  const tone = good === null ? styles.same : good ? styles.good : styles.bad
  return <span className={`${styles.badge} ${tone}`}>{value.label}</span>
}

/**
 * Quanto o saldo sobe ou desce até o fim do mês, pelo que está previsto (RN-42): "↓ R$ 280,00 até 31/01". Descer é o
 * normal de quem paga as contas, então fica neutro; só fica em terracota se o saldo previsto ficar negativo.
 */
function ProjectionBadge({ dashboard }: { dashboard: Dashboard }) {
  const change = toCents(dashboard.projectedBalance) - toCents(dashboard.balance)
  const arrow = change > 0n ? '↑' : change < 0n ? '↓' : '='
  const tone = toCents(dashboard.projectedBalance) < 0n ? styles.bad : change > 0n ? styles.good : styles.same
  const abs = change < 0n ? -change : change
  return (
    <span className={`${styles.badge} ${tone}`}>
      {`${arrow} ${formatMoney(fromCents(abs))} até ${formatDate(dashboard.projectedDate).slice(0, 5)}`}
    </span>
  )
}

function BalanceCard({ dashboard }: { dashboard: Dashboard }) {
  return (
    <Card title="Saldo nas contas" icon={Wallet}
      action={<Link to="/contas" className={styles.round} aria-label="Ver contas"><ArrowUpRight size={18} /></Link>}>
      <Headline value={dashboard.balance}>
        <ProjectionBadge dashboard={dashboard} />
      </Headline>
      <div className={styles.bottom}>
        <p className={styles.line}>
          <span>Previsto em {formatDate(dashboard.projectedDate).slice(0, 5)}</span>
          <span className={styles.lineValue}>{formatMoney(dashboard.projectedBalance)}</span>
        </p>
      </div>
    </Card>
  )
}

/** A pagar e a receber nos próximos 7 ou 30 dias, e os atrasados (RN-40). */
function NextDaysCard({ dashboard }: { dashboard: Dashboard }) {
  const [days, setDays] = useState<7 | 30>(7)
  const name = useId()
  const period = days === 7 ? dashboard.next7 : dashboard.next30
  const { payable, receivable } = dashboard.overdue
  const late = payable.count + receivable.count
  const lateTo = payable.count > 0 ? '/previstos?situacao=atrasados' : '/previstos?direcao=IN&situacao=atrasados'

  return (
    <Card title="Próximos dias" icon={CalendarClock} tone="inverse"
      action={<Link to="/previstos/agenda" className={styles.round} aria-label="Abrir Agenda"><ArrowUpRight size={18} /></Link>}>
      <div role="radiogroup" aria-label="Período" className={styles.pills}>
        {([7, 30] as const).map((option) => (
          <label key={option} className={styles.pill}>
            <input type="radio" name={name} checked={days === option} onChange={() => setDays(option)} />
            <span>{option} dias</span>
          </label>
        ))}
      </div>
      <div className={styles.split}>
        <p className={styles.splitItem}>
          <span className={styles.splitValue}>{formatMoney(period.payable)}</span>
          <span className={styles.splitLabel}>a pagar</span>
        </p>
        <p className={styles.splitItem}>
          <span className={styles.splitValue}>{formatMoney(period.receivable)}</span>
          <span className={styles.splitLabel}>a receber</span>
        </p>
      </div>
      {late > 0 && (
        <Link to={lateTo} className={styles.late}>
          <TriangleAlert size={16} aria-hidden="true" />
          <span>
            {late} {late === 1 ? 'atrasado' : 'atrasados'}
            {payable.count > 0 && ` · ${formatMoney(payable.amount)} a pagar`}
            {receivable.count > 0 && ` · ${formatMoney(receivable.amount)} a receber`}
          </span>
        </Link>
      )}
    </Card>
  )
}

/**
 * As faturas em aberto, com cara de cartão de crédito: o total e a fatura de vencimento mais próximo, com o "Pagar".
 * A fatura vem dos próximos em aberto da visão geral; se ela não estiver entre eles, fica o link para os cartões.
 */
function InvoicesCard({ dashboard }: { dashboard: Dashboard }) {
  const next = dashboard.upcoming
    .filter((entry) => entry.sourceType === 'INVOICE')
    .sort((a, b) => a.dueDate.localeCompare(b.dueDate))[0]
  const none = toCents(dashboard.openInvoices) === 0n

  return (
    <Card title="Faturas em aberto" icon={CreditCard} tone="art">
      <Money value={dashboard.openInvoices} className={styles.big} />
      <div className={styles.bottom}>
        {next ? (
          <div className={styles.invoice}>
            <p className={styles.invoiceText}>
              <span className={styles.invoiceName}>{next.description}</span>
              <span>Vence {formatDate(next.dueDate).slice(0, 5)} · {formatMoney(next.remainingAmount)}</span>
            </p>
            <Link to={`/previstos/quitar?ids=${next.id}`} className={styles.pay} aria-label={`Pagar ${next.description}`}>
              Pagar
            </Link>
          </div>
        ) : (
          <p className={styles.line}>
            <span>{none ? 'Nenhuma fatura em aberto.' : 'Veja as faturas em cada cartão.'}</span>
            <Link to="/contas" className={styles.inlineLink}>Cartões <ArrowRight size={14} aria-hidden="true" /></Link>
          </p>
        )}
      </div>
    </Card>
  )
}
