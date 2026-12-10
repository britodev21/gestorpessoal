import { useId, type ReactNode, type SelectHTMLAttributes } from 'react'
import styles from './FormField.module.css'

interface SelectFieldProps extends SelectHTMLAttributes<HTMLSelectElement> {
  label: string
  error?: string
  children: ReactNode
}

/** Campo de seleção com rótulo e erro, no mesmo visual de {@code FormField}. */
export function SelectField({ label, error, children, ...select }: SelectFieldProps) {
  const id = useId()
  const errorId = `${id}-error`
  return (
    <div className={styles.field}>
      <label className={styles.label} htmlFor={id}>{label}</label>
      <select
        id={id}
        className={styles.input}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? errorId : undefined}
        {...select}
      >
        {children}
      </select>
      {error && <p id={errorId} className={styles.error}>{error}</p>}
    </div>
  )
}
