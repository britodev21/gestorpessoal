import { vi } from 'vitest'
import type { InstallEnv } from '../services/pwa'

export const ANDROID = 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36'
export const IPHONE = 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 Version/18.1 Mobile/15E148 Safari/604.1'

/** Uma janela falsa para a instalação: eventos, o navegador e o `display-mode`. */
export function fakeWindow(userAgent: string, options: { standalone?: boolean; displayStandalone?: boolean } = {}) {
  return Object.assign(new EventTarget(), {
    navigator: { userAgent, platform: '', maxTouchPoints: 5, standalone: options.standalone },
    matchMedia: (query: string) => ({
      matches: query === '(display-mode: standalone)' && (options.displayStandalone ?? false),
    }),
  }) satisfies InstallEnv
}

/** O evento que o Chrome dispara quando o app pode ser instalado. */
export function installPrompt(outcome: 'accepted' | 'dismissed') {
  return Object.assign(new Event('beforeinstallprompt', { cancelable: true }), {
    prompt: vi.fn(async () => undefined),
    userChoice: Promise.resolve({ outcome, platform: 'web' }),
  })
}
