import { CreditCard as CardIcon } from 'lucide-react'
import { Link } from 'react-router'
import { formatMoney, fromCents, toCents } from '../../services/money'
import type { CreditCard } from '../../services/types'
import { brandLabel, dayMonth } from './cardLabels'
import styles from './Cards.module.css'

/**
 * Quanto do limite está usado: limite − disponível. Acima do limite (compra aceita com aviso, decisão 74), a barra
 * fica cheia e muda de cor. Sem limite, não há barra.
 */
export function LimitMeter({ card }: { card: CreditCard }) {
  const limit = toCents(card.creditLimit)
  if (limit <= 0n) return null
  const used = limit - toCents(card.available)
  const shown = used < 0n ? 0n : used > limit ? limit : used
  return (
    <div className={styles.meter} role="meter" aria-label="Limite usado" aria-valuemin={0}
      aria-valuemax={Number(limit) / 100} aria-valuenow={Number(used) / 100}
      aria-valuetext={`${formatMoney(fromCents(used))} de ${formatMoney(card.creditLimit)}`}>
      <div className={used > limit ? `${styles.meterFill} ${styles.meterOver}` : styles.meterFill}
        style={{ width: `${Number((shown * 100n) / limit)}%` }} />
    </div>
  )
}

/** Os cartões ativos em Contas: a fatura atual e o disponível de cada um (docs/architecture.md §10.6). */
export function CardList({ cards }: { cards: CreditCard[] }) {
  return (
    <ul className={styles.list} aria-label="Cartões ativos">
      {cards.map((card) => (
        <li key={card.id}>
          <Link to={`/cartoes/${card.id}`} className={styles.row}>
            <span className={styles.icon} aria-hidden="true"><CardIcon size={20} /></span>
            <span className={styles.info}>
              <span className={styles.name}>
                {card.name} <span className={styles.brand}>· {brandLabel(card.brand)}</span>
              </span>
              <span className={styles.line}>
                Fatura atual <span className={styles.value}>{formatMoney(card.currentInvoice.totalAmount)}</span>
                {' · fecha '}{dayMonth(card.currentInvoice.closingDate)}
              </span>
              <span className={styles.line}>
                Disponível <span className={styles.value}>{formatMoney(card.available)}</span>
                {' de '}{formatMoney(card.creditLimit)}
              </span>
              <LimitMeter card={card} />
            </span>
          </Link>
        </li>
      ))}
    </ul>
  )
}
