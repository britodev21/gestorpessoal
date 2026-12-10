import { useState } from 'react'
import { applyUpdate, useUpdateReady } from '../services/pwa'
import styles from './UpdateBanner.module.css'

/** Versão nova do app (§10.10, decisão 111): só troca quando a pessoa toca em "Atualizar". */
export function UpdateBanner() {
  const ready = useUpdateReady()
  const [updating, setUpdating] = useState(false)

  if (!ready) return null

  return (
    <div className={styles.banner} role="status">
      <span>Versão nova do app disponível.</span>
      <button type="button" className={styles.button} disabled={updating} onClick={() => {
        setUpdating(true)
        void applyUpdate()
      }}>
        Atualizar
      </button>
    </div>
  )
}
