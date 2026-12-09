import { useSyncExternalStore } from 'react'

/**
 * Instalação e versão nova do app (docs/architecture.md §10.10). Os dois estados ficam fora do React porque os
 * eventos do navegador chegam antes da primeira tela; os componentes leem com `useSyncExternalStore`.
 */
export type InstallOption = 'prompt' | 'ios' | 'none'

/** O que a instalação precisa da janela. */
export interface InstallEnv {
  addEventListener(type: string, listener: (event: Event) => void): void
  removeEventListener(type: string, listener: (event: Event) => void): void
  navigator: { userAgent: string; platform?: string; maxTouchPoints?: number; standalone?: boolean }
  matchMedia?: (query: string) => { matches: boolean }
}

/** O evento `beforeinstallprompt` do Chrome, do Edge e do Samsung Internet (ainda fora do TypeScript). */
interface InstallPromptEvent extends Event {
  prompt(): Promise<void>
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>
}

let deferred: InstallPromptEvent | null = null
let ios = false
let installed = false
let applyNewVersion: (() => Promise<void>) | null = null
const listeners = new Set<() => void>()

function notify() {
  listeners.forEach((listener) => listener())
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

/** iPhone e iPad (o iPad se apresenta como Mac, mas tem toque). */
function isIos(navigator: InstallEnv['navigator']): boolean {
  return /iPad|iPhone|iPod/.test(navigator.userAgent)
    || (navigator.platform === 'MacIntel' && (navigator.maxTouchPoints ?? 0) > 1)
}

function isStandalone(env: InstallEnv): boolean {
  return env.navigator.standalone === true || (env.matchMedia?.('(display-mode: standalone)').matches ?? false)
}

/** Começa a escutar o pedido de instalação; chamado ao abrir o app. Devolve a função que para. */
export function startInstallWatch(env: InstallEnv = window as unknown as InstallEnv): () => void {
  installed = isStandalone(env)
  ios = isIos(env.navigator)
  const onPrompt = (event: Event) => {
    // Sem isto o navegador mostra o próprio aviso; o app oferece a instalação no "Mais".
    event.preventDefault()
    deferred = event as InstallPromptEvent
    notify()
  }
  const onInstalled = () => {
    installed = true
    deferred = null
    notify()
  }
  env.addEventListener('beforeinstallprompt', onPrompt)
  env.addEventListener('appinstalled', onInstalled)
  notify()
  return () => {
    env.removeEventListener('beforeinstallprompt', onPrompt)
    env.removeEventListener('appinstalled', onInstalled)
  }
}

export function installOption(): InstallOption {
  if (installed) return 'none'
  if (deferred) return 'prompt'
  return ios ? 'ios' : 'none'
}

export function useInstallOption(): InstallOption {
  return useSyncExternalStore(subscribe, installOption, () => 'none')
}

/**
 * Abre o pedido de instalação do navegador. O mesmo pedido só pode ser aberto uma vez: recusado, a opção some até o
 * navegador oferecer de novo. Devolve se a pessoa aceitou.
 */
export async function promptInstall(): Promise<boolean> {
  const event = deferred
  if (!event) return false
  deferred = null
  await event.prompt()
  const { outcome } = await event.userChoice
  if (outcome === 'accepted') installed = true
  notify()
  return outcome === 'accepted'
}

/** O service worker da versão nova está esperando; `apply` troca para ela e recarrega. */
export function markUpdateReady(apply: () => Promise<void>): void {
  applyNewVersion = apply
  notify()
}

export function updateReady(): boolean {
  return applyNewVersion !== null
}

export function useUpdateReady(): boolean {
  return useSyncExternalStore(subscribe, updateReady, () => false)
}

export async function applyUpdate(): Promise<void> {
  await applyNewVersion?.()
}

/**
 * Recarrega quando a versão nova assume a página (o `clientsClaim` do service worker dispara o `controllerchange`).
 * O `registerSW` só recarrega sozinho se a página já era controlada ao abrir; na primeira visita o "Atualizar"
 * ficaria sem efeito. Se outra aba já trocou de versão, o `controllerchange` não vem mais: recarrega depois de
 * `fallbackMs` mesmo assim, para o botão não ficar parado.
 */
export function reloadWhenNewVersionTakesOver(container: EventTarget = navigator.serviceWorker,
  reload: () => void = () => window.location.reload(), fallbackMs = 4000): void {
  let done = false
  const once = () => {
    if (done) return
    done = true
    clearTimeout(timer)
    reload()
  }
  const timer = setTimeout(once, fallbackMs)
  container.addEventListener('controllerchange', once, { once: true })
}

/** O que `watchForUpdates` usa da página. */
export interface VisibilitySource {
  visibilityState: DocumentVisibilityState
  addEventListener(type: 'visibilitychange', listener: () => void): void
  removeEventListener(type: 'visibilitychange', listener: () => void): void
}

/**
 * Confere se há versão nova a cada hora e quando o app volta para a tela: no celular, o app instalado fica aberto
 * por dias. Sem internet, a conferência falha em silêncio e tenta de novo depois.
 */
export function watchForUpdates(registration: { update(): Promise<unknown> },
  doc: VisibilitySource = document, everyMs = 60 * 60 * 1000): () => void {
  const check = () => {
    registration.update().catch(() => undefined)
  }
  const onVisible = () => {
    if (doc.visibilityState === 'visible') check()
  }
  const timer = setInterval(check, everyMs)
  doc.addEventListener('visibilitychange', onVisible)
  return () => {
    clearInterval(timer)
    doc.removeEventListener('visibilitychange', onVisible)
  }
}

/** Só para testes: volta ao estado de quando o app abre. */
export function resetPwaState(): void {
  deferred = null
  ios = false
  installed = false
  applyNewVersion = null
  notify()
}
