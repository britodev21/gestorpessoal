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
const BAR_COLOR: Record<Theme, string> = { light: '#f4f6f3', dark: '#0f1412' }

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

/** Troca a preferência, salva no aparelho e aplica. */
export function setThemePreference(preference: ThemePreference): void {
  savePreference(preference)
  startTheme()
}
