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
import type { Category, CreditCard, Invoice, InvoiceItemKind } from '../../services/types'
import { dayMonth, INVOICE_STATUS_LABELS, monthLabel } from './cardLabels'
import styles from './Cards.module.css'

/** Rótulo dos itens que não são compra (§10.12). */
const KIND_LABELS: Partial<Record<InvoiceItemKind, string>> = {
  REFUND: 'Estorno', CHARGE: 'Encargo', CARRYOVER: 'Saldo levado',
}

/**
 * /cartoes/:id/faturas/:mes: uma fatura, com os totais, o resumo por categoria e os itens (docs/architecture.md §10.6
 * e §10.12).
 */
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
  const category = (id: string | null) => categories.find((option) => option.id === id)
  const credit = toCents(invoice.credit ?? '0') > 0n
  // Saldo levado (RN-115): só depois do fechamento e com restante a pagar ou crédito.
  const carriable = invoice.status !== 'OPEN' && (toCents(invoice.remainingAmount) > 0n || credit)
  // Encargo (RN-114): nunca na fatura paga.
  const chargeable = !(invoice.status === 'PAID' && toCents(invoice.paidAmount) > 0n)
  const base = `/cartoes/${card.id}/faturas/${invoice.month}`
  const totals = (invoice.byCategory ?? []).filter((total) => toCents(total.amount) > 0n)
  const largest = totals.reduce((max, total) => (toCents(total.amount) > max ? toCents(total.amount) : max), 0n)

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
          {credit ? (
            <p className={styles.totalItem}><span className={ui.muted}>Crédito</span>
              <span className={`${styles.value} ${styles.credit}`}>{formatMoney(invoice.credit)}</span></p>
          ) : (
            <p className={styles.totalItem}><span className={ui.muted}>Restante</span>
              <span className={styles.value}>{formatMoney(invoice.remainingAmount)}</span></p>
          )}
        </div>
        {(payable || carriable || chargeable) && (
          <div className={ui.actions}>
            {payable && <Link to={`/previstos/quitar?ids=${invoice.entryId}`} className={ui.primary}>Pagar fatura</Link>}
            {carriable && <Link to={`${base}/levar-saldo`} className={ui.secondary}>Levar o saldo para a próxima fatura</Link>}
            {chargeable && <Link to={`${base}/encargo`} className={ui.secondary}>Lançar encargo</Link>}
          </div>
        )}
      </section>

      {totals.length > 0 && (
        <section className={ui.card} aria-labelledby="categorias-titulo">
          <h2 id="categorias-titulo" className={ui.subtitle}>Por categoria</h2>
          <ul className={styles.categoryBars} aria-label="Total por categoria">
            {totals.map((total) => {
              const found = category(total.categoryId)
              const share = largest > 0n ? Number((toCents(total.amount) * 1000n) / largest) / 10 : 0
              return (
                <li key={total.categoryId} className={styles.categoryBar}>
                  <span className={styles.categoryName}>{found?.name ?? 'Categoria'}</span>
                  <span className={styles.barTrack} aria-hidden="true">
                    <span className={styles.barFill} style={{ width: `${share}%`, backgroundColor: found?.color }} />
                  </span>
                  <span className={`${styles.value} ${styles.barValue}`}>{formatMoney(total.amount)}</span>
                </li>
              )
            })}
          </ul>
        </section>
      )}

      <section className={ui.card} aria-labelledby="compras-titulo">
        <h2 id="compras-titulo" className={ui.subtitle}>Compras</h2>
        {items.length === 0 ? (
          <p className={ui.muted}>Nenhuma compra nesta fatura.</p>
        ) : (
          <ul className={styles.list} aria-label="Compras da fatura">
            {items.map((item) => (
              <li key={`${item.transactionId ?? item.description}-${item.installmentNumber ?? 0}`}
                className={item.canceled ? `${styles.itemRow} ${styles.canceled}` : styles.itemRow}>
                <span className={styles.itemDate}>{formatDate(item.date)}</span>
                <span className={styles.info}>
                  {item.transactionId === null ? (
                    <span className={styles.itemName}>{item.description}</span>
                  ) : (
                    <Link to={`/movimentacoes/${item.transactionId}`} className={styles.itemName}>{item.description}</Link>
                  )}
                  <span className={styles.line}>
                    {[KIND_LABELS[item.kind] ?? '', category(item.categoryId)?.name ?? '',
                      (item.installmentCount ?? 1) > 1 ? `parcela ${item.installmentNumber} de ${item.installmentCount}` : '',
                      item.canceled ? 'Cancelada' : '']
                      .filter(Boolean).join(' · ')}
                  </span>
                </span>
                <span className={toCents(item.amount) < 0n ? `${styles.value} ${styles.credit}` : styles.value}>
                  {toCents(item.amount) < 0n ? `−${formatMoney(item.amount.replace('-', ''))}` : formatMoney(item.amount)}
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </>
  )
}
