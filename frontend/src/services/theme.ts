import { useSyncExternalStore } from 'react'

/**
 * Tema claro e escuro (docs/architecture.md §10.8, decisão 91). A preferência fica no aparelho; "system" segue o
 * tema do aparelho e muda junto com ele. O tema aplicado vai em `data-theme` no `<html>`, e o CSS troca as cores.
 * O `public/tema.js` faz o mesmo antes da primeira pintura, para a tela não piscar.
 */
export type ThemePreference = 'system' | 'light' | 'dark'
export type Theme = 'light' | 'dark'

const KEY = 'gestor.tema'
const QUERY = '(prefers-color-scheme: dark)'
/** A barra do sistema com o fundo da tela de cada tema (`--color-bg`, decisão 112). */
const BAR_COLOR: Record<Theme, string> = { light: '#efeff1', dark: '#252429' }
/**
 * A barra de status do app instalado no iPhone (§10.19, decisão 151). Com "default" o iOS pinta uma barra branca
 * opaca e ignora o theme-color; no escuro ela fica transparente, o topo do app passa por baixo e o relógio fica
 * claro. O iPhone lê ao abrir o app; o `public/tema.js` escolhe antes disso.
 */
const STATUS_BAR: Record<Theme, string> = { light: 'default', dark: 'black-translucent' }

/** O que `applyTheme` precisa do `matchMedia`. */
export interface DarkQuery {
  matches: boolean
  addEventListener(type: 'change', listener: () => void): void
  removeEventListener(type: 'change', listener: () => void): void
}

export function readPreference(storage: Storage = localStorage): ThemePreference {
  const stored = storage.getItem(KEY)
  return stored === 'light' || stored === 'dark' || stored === 'system' ? stored : 'system'
}

export function savePreference(preference: ThemePreference, storage: Storage = localStorage): void {
  storage.setItem(KEY, preference)
}

export function resolveTheme(preference: ThemePreference, deviceDark: boolean): Theme {
  if (preference === 'system') return deviceDark ? 'dark' : 'light'
  return preference
}

function darkQuery(): DarkQuery | null {
  return typeof window.matchMedia === 'function' ? window.matchMedia(QUERY) : null
}

/**
 * Aplica o tema e, com a preferência "system", acompanha o aparelho. Devolve a função que para de acompanhar.
 */
export function applyTheme(preference: ThemePreference, root: HTMLElement = document.documentElement,
  media: DarkQuery | null = darkQuery()): () => void {
  const apply = () => {
    const theme = resolveTheme(preference, media?.matches ?? false)
    root.dataset.theme = theme
    root.ownerDocument.querySelector('meta[name="theme-color"]')?.setAttribute('content', BAR_COLOR[theme])
    root.ownerDocument.querySelector('meta[name="apple-mobile-web-app-status-bar-style"]')
      ?.setAttribute('content', STATUS_BAR[theme])
  }
  apply()
  if (preference !== 'system' || !media) return () => undefined
  media.addEventListener('change', apply)
  return () => media.removeEventListener('change', apply)
}

let stop: () => void = () => undefined

/** Aplica a preferência salva; chamado ao abrir o app. */
export function startTheme(): void {
  stop()
  stop = applyTheme(readPreference())
}

const listeners = new Set<() => void>()

/** Troca a preferência, salva no aparelho, aplica e avisa as chaves de tema abertas (menu lateral e "Mais"). */
export function setThemePreference(preference: ThemePreference): void {
  savePreference(preference)
  startTheme()
  listeners.forEach((listener) => listener())
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

/** A preferência salva; todas as chaves de tema mostram a mesma. */
export function useThemePreference(): ThemePreference {
  return useSyncExternalStore(subscribe, () => readPreference(), () => 'system')
}
