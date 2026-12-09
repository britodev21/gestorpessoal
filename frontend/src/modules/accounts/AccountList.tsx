import { Banknote, CreditCard, Landmark, Wallet } from 'lucide-react'
import { Link } from 'react-router'
import { formatMoney } from '../../services/money'
import type { Account, AccountType } from '../../services/types'
import { accountTypeLabel } from './accountTypes'
import styles from './Accounts.module.css'

const TYPE_ICONS: Record<AccountType, typeof Landmark> = {
  BANK: Landmark, WALLET: Wallet, CASH: Banknote, CREDIT_CARD: CreditCard,
}

/** Contas ativas com tipo e saldo atual; cada uma leva à edição. */
export function AccountList({ accounts }: { accounts: Account[] }) {
  return (
    <ul className={styles.list} aria-label="Contas ativas">
      {accounts.map((account) => {
        const Icon = TYPE_ICONS[account.type]
        const negative = account.balance.startsWith('-')
        return (
          <li key={account.id}>
            <Link to={`/contas/${account.id}`} className={styles.row}>
              <span className={styles.icon} aria-hidden="true"><Icon size={20} /></span>
              <span className={styles.info}>
                <span className={styles.name}>{account.name}</span>
                <span className={styles.type}>{accountTypeLabel(account.type)}</span>
              </span>
              <span className={negative ? `${styles.balance} ${styles.negative}` : styles.balance}>
                {formatMoney(account.balance)}
              </span>
            </Link>
          </li>
        )
      })}
    </ul>
  )
}
