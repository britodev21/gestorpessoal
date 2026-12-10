import { CircleAlert, CircleCheck } from 'lucide-react'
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
  const Icon = tone === 'error' ? CircleAlert : CircleCheck
  return (
    <div className={`${styles.alert} ${styles[tone]}`} role={tone === 'error' ? 'alert' : 'status'}>
      <Icon className={styles.icon} size={18} aria-hidden="true" />
      <div className={styles.body}>
        <strong className={styles.title}>{title}</strong>
        {detail && <p className={styles.detail}>{detail}</p>}
        {upgrade && <Link to="/plano" className={styles.upgrade}>Ver planos</Link>}
      </div>
    </div>
  )
}
