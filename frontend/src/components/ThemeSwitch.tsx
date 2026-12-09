import { useId, useState } from 'react'
import { readPreference, setThemePreference, type ThemePreference } from '../services/theme'
import styles from './ThemeSwitch.module.css'

const OPTIONS: { value: ThemePreference; label: string }[] = [
  { value: 'system', label: 'Sistema' },
  { value: 'light', label: 'Claro' },
  { value: 'dark', label: 'Escuro' },
]

/** "Tema: Sistema · Claro · Escuro" (§10.8, decisão 91). A escolha fica no aparelho. */
export function ThemeSwitch() {
  const [preference, setPreference] = useState<ThemePreference>(() => readPreference())
  const name = useId()
  const labelId = useId()

  function choose(next: ThemePreference) {
    setPreference(next)
    setThemePreference(next)
  }

  return (
    <div role="radiogroup" aria-labelledby={labelId} className={styles.group}>
      <span id={labelId} className={styles.label}>Tema</span>
      <div className={styles.options}>
        {OPTIONS.map((option) => (
          <label key={option.value} className={styles.option}>
            <input type="radio" name={name} value={option.value} checked={preference === option.value}
              onChange={() => choose(option.value)} />
            <span>{option.label}</span>
          </label>
        ))}
      </div>
    </div>
  )
}
