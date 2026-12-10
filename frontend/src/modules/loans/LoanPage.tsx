import { useCallback, useMemo, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { TextAreaField } from '../../components/TextAreaField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { formatDate } from '../../services/dates'
import { createLoanApi, type LoanApi } from '../../services/loanApi'
import { formatMoney } from '../../services/money'
import type { Loan } from '../../services/types'
import { statusLabel } from '../schedule/scheduleLabels'
import { LOAN_STATUS_LABELS, systemLine } from './loanLabels'
import styles from './Loans.module.css'

/** /previstos/emprestimos/:id: saldo devedor, pago e o cronograma, com o cancelamento (§10.13, RN-104 a RN-106). */
export function LoanPage() {
  const { id = '' } = useParams()
  const { api } = useAuth()
  const loanApi = useMemo(() => createLoanApi(api), [api])
  const load = useCallback(() => loanApi.get(id), [loanApi, id])
  const { state } = useTenantData(load)
  const [error, setError] = useState<FormError | null>(null)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>{state.status === 'ready' ? state.data.name : 'Empréstimo'}</h1>
        <Link to="/previstos/emprestimos">Voltar para empréstimos</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando empréstimo…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {error && <FormAlert title={error.title} detail={error.detail} />}
      {state.status === 'ready' && (
        <LoanView loan={state.data} loanApi={loanApi} onError={(failure) => setError(toFormError(failure))} />
      )}
    </div>
  )
}

function LoanView({ loan, loanApi, onError }: { loan: Loan; loanApi: LoanApi; onError: (error: unknown) => void }) {
  const installments = loan.installments ?? []
  return (
    <>
      <section className={`${ui.card} ${styles.hero}`}>
        <p className={styles.heroMeta}>
          <span>{loan.lender ?? 'Sem credor informado'}</span>
          <span className={styles.tag}>{LOAN_STATUS_LABELS[loan.status]}</span>
        </p>
        <p className={styles.balance}><span className={ui.muted}>Saldo devedor</span>
          <span className={styles.balanceValue}>{formatMoney(loan.balance)}</span></p>
        <p className={styles.line}>
          Pago {loan.paidCount} de {loan.installmentCount} · {formatMoney(loan.paidAmount)} de {formatMoney(loan.totalAmount)}
        </p>
        <p className={styles.line}>Juros no contrato {formatMoney(loan.totalInterest)} · {systemLine(loan)}</p>
        {loan.cancelReason && <p className={ui.muted}>Cancelado: {loan.cancelReason}</p>}
      </section>

      <section className={ui.card} aria-labelledby="cronograma-titulo">
        <h2 id="cronograma-titulo" className={ui.subtitle}>Cronograma</h2>
        <ul className={styles.schedule} aria-label="Cronograma">
          {installments.map((installment) => (
            <li key={installment.number} className={styles.row}>
              <span className={styles.rowMain}>
                {installment.entryId ? (
                  <Link to={`/previstos/${installment.entryId}`}>Parcela {installment.number}</Link>
                ) : (
                  <span>Parcela {installment.number}</span>
                )}
                <span className={ui.muted}>{formatDate(installment.dueDate)}</span>
              </span>
              <span className={styles.rowSplit}>
                {installment.interest !== null && installment.principal !== null
                  ? `juros ${formatMoney(installment.interest)} · amort. ${formatMoney(installment.principal)}` : ''}
              </span>
              <span className={styles.rowEnd}>
                <span className={styles.value}>{formatMoney(installment.amount)}</span>
                <span className={styles.tag}>{statusLabel(installment.status, 'OUT')}</span>
              </span>
            </li>
          ))}
        </ul>
      </section>

      {loan.status === 'ACTIVE' && <CancelLoan loan={loan} loanApi={loanApi} onError={onError} />}
    </>
  )
}

/** Cancelar com motivo: as parcelas em aberto e o recebimento são cancelados; as pagas continuam (RN-106). */
function CancelLoan({ loan, loanApi, onError }: { loan: Loan; loanApi: LoanApi; onError: (error: unknown) => void }) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const [open, setOpen] = useState(false)
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | undefined>()
  const [busy, setBusy] = useState(false)
  const busyRef = useRef(false)

  async function confirm() {
    if (busyRef.current) return
    if (!reason.trim()) {
      setError('Informe o motivo.')
      return
    }
    busyRef.current = true
    setBusy(true)
    try {
      await loanApi.cancel(loan.id, reason.trim())
      navigate('/previstos/emprestimos')
    } catch (cancelError) {
      const fields = fieldErrorsOf(cancelError)
      if (fields.reason) setError(fields.reason)
      else onError(cancelError)
      busyRef.current = false
      setBusy(false)
    }
  }

  if (!open) {
    return (
      <div className={`${ui.actions} ${ui.dangerZone}`}>
        <button type="button" className={ui.danger} onClick={() => setOpen(true)} disabled={!online}>
          Cancelar contrato
        </button>
      </div>
    )
  }
  return (
    <div className={ui.dangerZone} role="group" aria-label="Cancelar contrato">
      <TextAreaField label="Motivo do cancelamento" value={reason} onChange={(e) => setReason(e.target.value)}
        maxLength={255} error={error} />
      <p className={ui.muted}>As parcelas em aberto e o dinheiro recebido são cancelados. As pagas continuam.</p>
      <div className={ui.actions}>
        <button type="button" className={ui.dangerSolid} onClick={confirm} disabled={!online || busy}>
          Confirmar cancelamento
        </button>
        <button type="button" className={ui.secondary} onClick={() => setOpen(false)} disabled={busy}>Voltar</button>
      </div>
    </div>
  )
}
