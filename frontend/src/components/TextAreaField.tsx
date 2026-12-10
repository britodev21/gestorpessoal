import { useId, type TextareaHTMLAttributes } from 'react'
import styles from './FormField.module.css'

interface TextAreaFieldProps extends TextareaHTMLAttributes<HTMLTextAreaElement> {
  label: string
  error?: string
}

/** Campo de texto longo com rótulo e erro, no mesmo visual de {@code FormField}. */
export function TextAreaField({ label, error, rows = 3, ...textarea }: TextAreaFieldProps) {
  const id = useId()
  const errorId = `${id}-error`
  return (
    <div className={styles.field}>
      <label className={styles.label} htmlFor={id}>{label}</label>
      <textarea
        id={id}
        rows={rows}
        className={styles.input}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? errorId : undefined}
        {...textarea}
      />
      {error && <p id={errorId} className={styles.error}>{error}</p>}
    </div>
  )
}
