import { FormAlert } from './FormAlert'
import styles from './ConnectionProblem.module.css'

/** Sessão não pôde ser conferida (sem conexão ou servidor fora). Não é logout. */
export function ConnectionProblem({ onRetry }: { onRetry: () => void }) {
  return (
    <div className={styles.screen}>
      <div className={styles.card}>
        <FormAlert
          title="Não foi possível conectar"
          detail="Verifique sua internet. Vamos tentar de novo assim que a conexão voltar."
        />
        <button className={styles.retry} type="button" onClick={onRetry}>Tentar de novo</button>
      </div>
    </div>
  )
}
