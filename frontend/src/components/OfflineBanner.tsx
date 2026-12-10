import { useOnlineStatus } from '../hooks/useOnlineStatus'
import styles from './OfflineBanner.module.css'

export function OfflineBanner() {
  const online = useOnlineStatus()
  if (online) {
    return null
  }
  return (
    <div className={styles.banner} role="status">
      Sem conexão. As alterações ficam bloqueadas até a internet voltar.
    </div>
  )
}
