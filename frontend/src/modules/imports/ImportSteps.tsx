import styles from './Imports.module.css'

const STEPS = ['Arquivo', 'Colunas', 'Revisão'] as const

/** "1 Arquivo · 2 Colunas · 3 Revisão" no topo das telas da importação (§10.9). */
export function ImportSteps({ current }: { current: 1 | 2 | 3 }) {
  return (
    <ol className={styles.steps} aria-label="Passos da importação">
      {STEPS.map((label, index) => {
        const step = index + 1
        const state = step < current ? styles.stepDone : step === current ? styles.stepCurrent : ''
        return (
          <li key={label} className={`${styles.step} ${state}`} aria-current={step === current ? 'step' : undefined}>
            <span className={styles.stepNumber} aria-hidden="true">{step}</span>
            {label}
          </li>
        )
      })}
    </ol>
  )
}
