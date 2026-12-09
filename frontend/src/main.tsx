import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { registerSW } from 'virtual:pwa-register'
import './styles/global.css'
import App from './App'
import { markUpdateReady, startInstallWatch, watchForUpdates } from './services/pwa'
import { startTheme } from './services/theme'

startTheme()
startInstallWatch()

// Service worker só do app shell (§8). Versão nova espera o "Atualizar" (§10.10, decisão 111).
const updateServiceWorker = registerSW({
  onNeedRefresh: () => markUpdateReady(() => updateServiceWorker(true)),
  onRegisteredSW: (_url, registration) => {
    if (registration) watchForUpdates(registration)
  },
})

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
