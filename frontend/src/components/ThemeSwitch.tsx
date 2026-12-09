import { useId } from 'react'
import { setThemePreference, type ThemePreference, useThemePreference } from '../services/theme'
import styles from './ThemeSwitch.module.css'

const OPTIONS: { value: ThemePreference; label: string }[] = [
  { value: 'system', label: 'Sistema' },
  { value: 'light', label: 'Claro' },
  { value: 'dark', label: 'Escuro' },
]

/** "Tema: Sistema · Claro · Escuro" (§10.8, decisão 91). A escolha fica no aparelho. */
export function ThemeSwitch() {
  const preference = useThemePreference()
  const name = useId()
  const labelId = useId()

  return (
    <div role="radiogroup" aria-labelledby={labelId} className={styles.group}>
      <span id={labelId} className={styles.label}>Tema</span>
      <div className={styles.options}>
        {OPTIONS.map((option) => (
          <label key={option.value} className={styles.option}>
            <input type="radio" name={name} value={option.value} checked={preference === option.value}
              onChange={() => setThemePreference(option.value)} />
            <span>{option.label}</span>
          </label>
        ))}
      </div>
    </div>
  )
}
