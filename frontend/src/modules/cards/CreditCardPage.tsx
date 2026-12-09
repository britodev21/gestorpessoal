import { useCallback, useMemo, useRef, useState } from 'react'
import { Link, useParams } from 'react-router'
import { toFormError, type FormError } from '../../components/apiErrors'
import { ConfirmAction } from '../../components/ConfirmAction'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createAccountApi } from '../../services/accountApi'
import { createCreditCardApi } from '../../services/creditCardApi'
import { formatMoney, fromCents, toCents } from '../../services/money'
import type { CreditCard, Invoice } from '../../services/types'
import { LimitMeter } from './CardList'
import { brandLabel, dayMonth, INVOICE_STATUS_LABELS, monthLabel, monthName } from './cardLabels'
import styles from './Cards.module.css'

/** /cartoes/:id: o limite, a fatura atual em destaque e as faturas (docs/architecture.md §10.6). */
export function CreditCardPage() {
  const { id = '' } = useParams()
  const { api } = useAuth()
  const cardApi = useMemo(() => createCreditCardApi(api), [api])
  const load = useCallback(() => cardApi.getCard(id), [cardApi, id])
  const { state, reload } = useTenantData(load)

  return (
    <div className={ui.page}>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando cartão…</p>}
      {state.status === 'error' && (
        <>
          <FormAlert title={state.error.title} detail={state.error.detail} />
          <Link to="/contas">Voltar para contas</Link>
        </>
      )}
      {state.status === 'ready' && <CardView card={state.data} reload={reload} />}
    </div>
  )
}

function CardView({ card, reload }: { card: CreditCard; reload: () => void }) {
  const { api } = useAuth()
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const online = useOnlineStatus()
  const [error, setError] = useState<FormError | null>(null)
  const reactivatingRef = useRef(false)
  const [reactivating, setReactivating] = useState(false)
  const used = toCents(card.creditLimit) - toCents(card.available)

  async function archive() {
    setError(null)
    try {
      await accountApi.archiveAccount(card.accountId)
      reload()
    } catch (failure) {
      setError(toFormError(failure))
    }
  }

  async function reactivate() {
    // O ref barra o segundo clique antes de o botão ser desabilitado na tela.
    if (reactivatingRef.current) return
    reactivatingRef.current = true
    setReactivating(true)
    setError(null)
    try {
      await accountApi.reactivateAccount(card.accountId)
      reload()
    } catch (failure) {
      setError(toFormError(failure))
    } finally {
      reactivatingRef.current = false
      setReactivating(false)
    }
  }

  return (
    <>
      <header className={ui.headerRow}>
        <div>
          <h1 className={ui.title}>{card.name}</h1>
          <p className={ui.muted}>{brandLabel(card.brand)}</p>
        </div>
        <Link to="/contas">Voltar para contas</Link>
      </header>
      {error && <FormAlert title={error.title} detail={error.detail} />}
      {!card.active && (
        <div className={ui.notice}>
          <p className={ui.muted}>Cartão arquivado.</p>
          <button type="button" className={ui.secondary} onClick={reactivate} disabled={!online || reactivating}>
            Reativar
          </button>
        </div>
      )}

      <section className={`${ui.card} ${styles.limit}`}>
        <p className={styles.line}>
          Limite usado <span className={styles.value}>{formatMoney(fromCents(used < 0n ? 0n : used))}</span>
        </p>
        <p className={styles.line}>
          Disponível <span className={styles.value}>{formatMoney(card.available)}</span>
          {' de '}{formatMoney(card.creditLimit)}
        </p>
        <LimitMeter card={card} />
      </section>

      <CurrentInvoice card={card} />

      <section className={ui.card} aria-labelledby="faturas-titulo">
        <h2 id="faturas-titulo" className={ui.subtitle}>Faturas</h2>
        {(card.invoices ?? []).length === 0
          ? <p className={ui.muted}>Nenhuma fatura ainda.</p>
          : <InvoiceList cardId={card.id} invoices={card.invoices ?? []} />}
      </section>

      <div className={`${ui.actions} ${ui.dangerZone}`}>
        <Link to={`/cartoes/${card.id}/editar`} className={ui.secondary}>Editar cartão</Link>
        {card.active && (
          <ConfirmAction label="Arquivar" confirmLabel="Confirmar arquivamento"
            message={`Arquivar o cartão ${card.name}? Só dá para arquivar com as faturas pagas.`}
            onConfirm={archive} disabled={!online} />
        )}
      </div>
    </>
  )
}

/** A fatura em que cai uma compra feita hoje, em destaque, com "Nova compra" (§10.6). */
function CurrentInvoice({ card }: { card: CreditCard }) {
  const invoice = card.currentInvoice
  const title = `Fatura de ${monthName(invoice.month)} · ${INVOICE_STATUS_LABELS[invoice.status]}`
  return (
    <section className={`${ui.card} ${styles.hero}`} aria-labelledby="fatura-atual">
      <h2 id="fatura-atual" className={ui.subtitle}>{title}</h2>
      <p className={styles.heroValue}>{formatMoney(invoice.totalAmount)}</p>
      <p className={ui.muted}>Fecha {dayMonth(invoice.closingDate)} · vence {dayMonth(invoice.dueDate)}</p>
      <div className={ui.actions}>
        {card.active && (
          <Link to={`/movimentacoes/nova?tipo=EXPENSE&conta=${card.accountId}`} className={ui.primary}>
            Nova compra
          </Link>
        )}
        {invoice.entryId && (
          <Link to={`/cartoes/${card.id}/faturas/${invoice.month}`} className={ui.secondary}>Ver fatura</Link>
        )}
      </div>
    </section>
  )
}

/** As faturas, das futuras às antigas, com a situação e "Pagar" nas fechadas que têm restante. */
function InvoiceList({ cardId, invoices }: { cardId: string; invoices: Invoice[] }) {
  return (
    <ul className={styles.list} aria-label="Faturas">
      {invoices.map((invoice) => {
        const label = monthLabel(invoice.month)
        // Na lista, "Pagar" só depois do fechamento; a fatura aberta se paga pela página dela.
        const payable = invoice.entryId !== null && invoice.status !== 'OPEN' && toCents(invoice.remainingAmount) > 0n
        return (
          <li key={invoice.month} className={styles.invoiceRow}>
            <Link to={`/cartoes/${cardId}/faturas/${invoice.month}`} className={styles.invoiceMonth}>{label}</Link>
            <span className={styles.value}>{formatMoney(invoice.totalAmount)}</span>
            <span className={invoice.status === 'OVERDUE' ? `${styles.tag} ${styles.tagAlert}` : styles.tag}>
              {INVOICE_STATUS_LABELS[invoice.status]}
            </span>
            {payable && (
              <Link to={`/previstos/quitar?ids=${invoice.entryId}`} className={styles.pay} aria-label={`Pagar ${label}`}>
                Pagar
              </Link>
            )}
          </li>
        )
      })}
    </ul>
  )
}
