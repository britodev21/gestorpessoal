import { useCallback, useMemo } from 'react'
import { Link, useParams } from 'react-router'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData } from '../../hooks/useTenantData'
import { createCategoryApi } from '../../services/categoryApi'
import { createCreditCardApi } from '../../services/creditCardApi'
import { formatDate } from '../../services/dates'
import { formatMoney, toCents } from '../../services/money'
import type { Category, CreditCard, Invoice } from '../../services/types'
import { dayMonth, INVOICE_STATUS_LABELS, monthLabel } from './cardLabels'
import styles from './Cards.module.css'

/** /cartoes/:id/faturas/:mes: uma fatura, com os totais e as compras (docs/architecture.md §10.6). */
export function InvoicePage() {
  const { id = '', mes = '' } = useParams()
  const { api } = useAuth()
  const cardApi = useMemo(() => createCreditCardApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => Promise.all([cardApi.getCard(id), cardApi.getInvoice(id, mes),
    categoryApi.listCategories()]), [cardApi, categoryApi, id, mes])
  const { state } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>{/^\d{4}-\d{2}$/.test(mes) ? `Fatura de ${monthLabel(mes)}` : 'Fatura'}</h1>
        <Link to={`/cartoes/${id}`}>Voltar para o cartão</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando fatura…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <InvoiceView card={state.data[0]} invoice={state.data[1]} categories={state.data[2]} />
      )}
    </div>
  )
}

interface InvoiceViewProps {
  card: CreditCard
  invoice: Invoice
  categories: Category[]
}

function InvoiceView({ card, invoice, categories }: InvoiceViewProps) {
  const payable = invoice.entryId !== null && toCents(invoice.remainingAmount) > 0n
  const items = invoice.items ?? []
  const categoryName = (id: string | null) => categories.find((category) => category.id === id)?.name ?? ''

  return (
    <>
      <section className={`${ui.card} ${styles.hero}`}>
        <p className={styles.heroMeta}>
          <span className={styles.brand}>{card.name}</span>
          <span className={invoice.status === 'OVERDUE' ? `${styles.tag} ${styles.tagAlert}` : styles.tag}>
            {INVOICE_STATUS_LABELS[invoice.status]}
          </span>
        </p>
        <p className={ui.muted}>Fecha {dayMonth(invoice.closingDate)} · vence {dayMonth(invoice.dueDate)}</p>
        <div className={styles.totals}>
          <p className={styles.totalItem}><span className={ui.muted}>Total</span>
            <span className={styles.heroValue}>{formatMoney(invoice.totalAmount)}</span></p>
          <p className={styles.totalItem}><span className={ui.muted}>Pago</span>
            <span className={styles.value}>{formatMoney(invoice.paidAmount)}</span></p>
          <p className={styles.totalItem}><span className={ui.muted}>Restante</span>
            <span className={styles.value}>{formatMoney(invoice.remainingAmount)}</span></p>
        </div>
        {payable && (
          <div className={ui.actions}>
            <Link to={`/previstos/quitar?ids=${invoice.entryId}`} className={ui.primary}>Pagar fatura</Link>
          </div>
        )}
      </section>

      <section className={ui.card} aria-labelledby="compras-titulo">
        <h2 id="compras-titulo" className={ui.subtitle}>Compras</h2>
        {items.length === 0 ? (
          <p className={ui.muted}>Nenhuma compra nesta fatura.</p>
        ) : (
          <ul className={styles.list} aria-label="Compras da fatura">
            {items.map((item) => (
              <li key={`${item.transactionId}-${item.installmentNumber}`}
                className={item.canceled ? `${styles.itemRow} ${styles.canceled}` : styles.itemRow}>
                <span className={styles.itemDate}>{formatDate(item.date)}</span>
                <span className={styles.info}>
                  <Link to={`/movimentacoes/${item.transactionId}`} className={styles.itemName}>{item.description}</Link>
                  <span className={styles.line}>
                    {[categoryName(item.categoryId),
                      item.installmentCount > 1 ? `parcela ${item.installmentNumber} de ${item.installmentCount}` : '',
                      item.canceled ? 'Cancelada' : '']
                      .filter(Boolean).join(' · ')}
                  </span>
                </span>
                <span className={styles.value}>{formatMoney(item.amount)}</span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </>
  )
}
