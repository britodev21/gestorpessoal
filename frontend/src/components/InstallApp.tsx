import { Download } from 'lucide-react'
import { useId, useState } from 'react'
import { promptInstall, useInstallOption } from '../services/pwa'
import styles from './InstallApp.module.css'

/**
 * "Instalar app" (§10.10, decisão 110). Só aparece quando dá para instalar: abre o pedido do navegador ou, no
 * iPhone e no iPad, que não têm esse pedido, mostra o passo a passo.
 */
export function InstallApp({ className }: { className?: string }) {
  const option = useInstallOption()
  const [showSteps, setShowSteps] = useState(false)
  const stepsId = useId()

  if (option === 'none') return null

  const label = (
    <>
      <Download size={18} aria-hidden="true" />
      Instalar app
    </>
  )

  if (option === 'prompt') {
    return (
      <button type="button" className={className} onClick={() => void promptInstall()}>
        {label}
      </button>
    )
  }

  return (
    <div className={styles.install}>
      <button type="button" className={className} aria-expanded={showSteps} aria-controls={stepsId}
        onClick={() => setShowSteps((shown) => !shown)}>
        {label}
      </button>
      {showSteps && (
        <p id={stepsId} className={styles.steps}>
          Para instalar, toque em Compartilhar e depois em "Adicionar à Tela de Início".
        </p>
      )}
    </div>
  )
}
