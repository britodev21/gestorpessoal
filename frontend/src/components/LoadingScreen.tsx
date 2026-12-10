import styles from './LoadingScreen.module.css'

export function LoadingScreen() {
  return (
    <div className={styles.screen} role="status">
      Carregando…
    </div>
  )
}
