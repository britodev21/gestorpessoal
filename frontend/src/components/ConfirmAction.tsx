import { useState } from 'react'
import ui from './ui.module.css'
import styles from './ConfirmAction.module.css'

interface ConfirmActionProps {
  label: string
  confirmLabel: string
  message: string
  /** Erros ficam com quem chama (por exemplo, para mostrar um alerta). */
  onConfirm: () => Promise<void>
  disabled?: boolean
}

/** Botão que pede confirmação na própria página antes de executar a ação. */
export function ConfirmAction({ label, confirmLabel, message, onConfirm, disabled = false }: ConfirmActionProps) {
  const [confirming, setConfirming] = useState(false)
  const [busy, setBusy] = useState(false)

  async function confirm() {
    setBusy(true)
    try {
      await onConfirm()
    } finally {
      setBusy(false)
      setConfirming(false)
    }
  }

  if (!confirming) {
    return (
      <button type="button" className={ui.danger} onClick={() => setConfirming(true)} disabled={disabled}>
        {label}
      </button>
    )
  }
  return (
    <div className={styles.confirm} role="group" aria-label={label}>
      <p className={styles.message}>{message}</p>
      <div className={ui.actions}>
        <button type="button" className={ui.dangerSolid} onClick={confirm} aria-busy={busy || undefined} disabled={disabled || busy}>
          {confirmLabel}
        </button>
        <button type="button" className={ui.secondary} onClick={() => setConfirming(false)} disabled={busy}>
          Cancelar
        </button>
      </div>
    </div>
  )
}
