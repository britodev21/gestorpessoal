import { Link } from 'react-router'
import styles from './FormAlert.module.css'

interface FormAlertProps {
  title: string
  detail?: string
  tone?: 'error' | 'success'
  /** Recurso do plano Pro: mostra o link "Ver planos" (§10.16). */
  upgrade?: boolean
}

export function FormAlert({ title, detail, tone = 'error', upgrade = false }: FormAlertProps) {
  return (
    <div className={`${styles.alert} ${styles[tone]}`} role={tone === 'error' ? 'alert' : 'status'}>
      <strong className={styles.title}>{title}</strong>
      {detail && <p className={styles.detail}>{detail}</p>}
      {upgrade && <Link to="/plano" className={styles.detail}>Ver planos</Link>}
    </div>
  )
}
