import { afterEach, describe, expect, it } from 'vitest'
import { applyTheme, readPreference, resolveTheme, savePreference } from './theme'

/** Um matchMedia falso que deixa o teste trocar o tema do aparelho. */
function fakeMedia(matches: boolean) {
  const listeners = new Set<() => void>()
  return {
    matches,
    addEventListener: (_: string, listener: () => void) => listeners.add(listener),
    removeEventListener: (_: string, listener: () => void) => listeners.delete(listener),
    change(next: boolean) {
      this.matches = next
      listeners.forEach((listener) => listener())
    },
    listeners,
  }
}

afterEach(() => {
  localStorage.clear()
  delete document.documentElement.dataset.theme
})

describe('theme', () => {
  it('resolves the system preference from the device', () => {
    expect(resolveTheme('system', true)).toBe('dark')
    expect(resolveTheme('system', false)).toBe('light')
    expect(resolveTheme('dark', false)).toBe('dark')
    expect(resolveTheme('light', true)).toBe('light')
  })

  it('stores the preference on the device', () => {
    savePreference('dark')

    expect(localStorage.getItem('gestor.tema')).toBe('dark')
    expect(readPreference()).toBe('dark')
  })

  it('ignores junk in storage', () => {
    localStorage.setItem('gestor.tema', 'azul')

    expect(readPreference()).toBe('system')
  })

  it('follows the device while the preference is system', () => {
    const media = fakeMedia(false)
    const root = document.documentElement

    const stop = applyTheme('system', root, media)
    expect(root.dataset.theme).toBe('light')
    media.change(true)
    expect(root.dataset.theme).toBe('dark')

    stop()
    expect(media.listeners.size).toBe(0)
  })

  it('paints the system bar with the background of the chosen theme', () => {
    const meta = document.createElement('meta')
    meta.name = 'theme-color'
    meta.content = '#f4f6f3'
    document.head.append(meta)
    const media = fakeMedia(false)

    applyTheme('system', document.documentElement, media)
    expect(meta.content).toBe('#efeff1')
    media.change(true)
    expect(meta.content).toBe('#252429')

    meta.remove()
  })

  it('lets the dark theme paint behind the iPhone status bar, and keeps the system bar in the light one', () => {
    const meta = document.createElement('meta')
    meta.name = 'apple-mobile-web-app-status-bar-style'
    meta.content = 'default'
    document.head.append(meta)
    const media = fakeMedia(false)

    applyTheme('system', document.documentElement, media)
    expect(meta.content).toBe('default')
    media.change(true)
    expect(meta.content).toBe('black-translucent')
    applyTheme('light', document.documentElement, media)
    expect(meta.content).toBe('default')

    meta.remove()
  })

  it('does not follow the device with a fixed preference', () => {
    const media = fakeMedia(false)
    const root = document.documentElement

    applyTheme('dark', root, media)
    media.change(false)

    expect(root.dataset.theme).toBe('dark')
    expect(media.listeners.size).toBe(0)
  })
})
