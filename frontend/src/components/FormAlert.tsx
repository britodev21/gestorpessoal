import styles from './FormAlert.module.css'

interface FormAlertProps {
  title: string
  detail?: string
  tone?: 'error' | 'success'
}

export function FormAlert({ title, detail, tone = 'error' }: FormAlertProps) {
  return (
    <div className={`${styles.alert} ${styles[tone]}`} role={tone === 'error' ? 'alert' : 'status'}>
      <strong className={styles.title}>{title}</strong>
      {detail && <p className={styles.detail}>{detail}</p>}
    </div>
  )
}
