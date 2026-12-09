import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { registerSW } from 'virtual:pwa-register'
import './styles/global.css'
import App from './App'
import { markUpdateReady, reloadWhenNewVersionTakesOver, startInstallWatch, watchForUpdates } from './services/pwa'
import { startTheme } from './services/theme'

startTheme()
startInstallWatch()

// Service worker só do app shell (§8). Versão nova espera o "Atualizar" (§10.10, decisão 111): o toque manda o
// service worker novo assumir, e a página recarrega quando ele assume.
const updateServiceWorker = registerSW({
  onNeedRefresh: () => markUpdateReady(async () => {
    reloadWhenNewVersionTakesOver()
    await updateServiceWorker(false)
  }),
  onRegisteredSW: (_url, registration) => {
    if (registration) watchForUpdates(registration)
  },
})

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
