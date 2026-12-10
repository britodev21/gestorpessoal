import { formatMoney } from '../../services/money'
import styles from './Charts.module.css'

/** Um valor em reais com os centavos apagados (§10.8): "R$ 5.720" em destaque e ",00" mais claro. */
export function Money({ value, className }: { value: string; className?: string }) {
  const text = formatMoney(value)
  const comma = text.lastIndexOf(',')
  return (
    <span className={className}>
      {text.slice(0, comma)}
      <span className={styles.cents}>{text.slice(comma)}</span>
    </span>
  )
}
