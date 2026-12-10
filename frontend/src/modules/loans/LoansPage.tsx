import { Landmark } from 'lucide-react'
import { useCallback, useMemo } from 'react'
import { Link } from 'react-router'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData } from '../../hooks/useTenantData'
import { formatDate } from '../../services/dates'
import { createLoanApi } from '../../services/loanApi'
import { formatMoney } from '../../services/money'
import type { Loan } from '../../services/types'
import { ScheduleNav } from '../schedule/ScheduleNav'
import schedule from '../schedule/Schedule.module.css'
import { LOAN_STATUS_LABELS } from './loanLabels'
import styles from './Loans.module.css'

/** /previstos/emprestimos: os contratos, com o saldo devedor e a próxima parcela (docs/architecture.md §10.13). */
export function LoansPage() {
  const { api } = useAuth()
  const loanApi = useMemo(() => createLoanApi(api), [api])
  const load = useCallback(() => loanApi.list(), [loanApi])
  const { state } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>A pagar e receber</h1>
        <Link to="/previstos/emprestimos/novo" className={ui.primary}>Novo empréstimo</Link>
      </header>

      <ScheduleNav />

      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando empréstimos…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}

      {state.status === 'ready' && state.data.length === 0 && (
        <section className={`${ui.card} ${ui.empty}`}>
          <p className={ui.muted}>Nenhum empréstimo ainda.</p>
          <p className={ui.muted}>
            Empréstimos e financiamentos entram aqui com o cronograma: cada parcela vira um lançamento a pagar, e o
            saldo devedor cai a cada pagamento.
          </p>
        </section>
      )}

      {state.status === 'ready' && state.data.length > 0 && (
        <section className={ui.card}>
          <ul className={schedule.list} aria-label="Empréstimos">
            {state.data.map((loan) => <LoanRow key={loan.id} loan={loan} />)}
          </ul>
        </section>
      )}
    </div>
  )
}

function LoanRow({ loan }: { loan: Loan }) {
  return (
    <li className={schedule.item}>
      <Link to={`/previstos/emprestimos/${loan.id}`} className={schedule.row}>
        <span className={schedule.icon} style={{ backgroundColor: 'var(--color-inverse-surface)' }} aria-hidden="true">
          <Landmark size={18} color="var(--color-on-inverse)" />
        </span>
        <span className={schedule.info}>
          <span className={schedule.description}>{loan.name}</span>
          {loan.lender && <span className={schedule.meta}>{loan.lender}</span>}
          <span className={schedule.meta}>{loan.paidCount} de {loan.installmentCount} pagas</span>
          {loan.nextDueDate && loan.nextAmount && (
            <span className={schedule.meta}>Próxima {formatDate(loan.nextDueDate)} · {formatMoney(loan.nextAmount)}</span>
          )}
        </span>
        <span className={schedule.values}>
          <span className={styles.owed}>
            <span className={schedule.meta}>Saldo devedor</span>
            <span className={schedule.amount}>{formatMoney(loan.balance)}</span>
          </span>
          <span className={schedule.tag}>{LOAN_STATUS_LABELS[loan.status]}</span>
        </span>
      </Link>
    </li>
  )
}
