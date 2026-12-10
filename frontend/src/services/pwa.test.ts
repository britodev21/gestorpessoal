import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  applyUpdate,
  installOption,
  markUpdateReady,
  promptInstall,
  reloadWhenNewVersionTakesOver,
  resetPwaState,
  startInstallWatch,
  updateReady,
  watchForUpdates,
} from './pwa'
import { ANDROID, IPHONE, fakeWindow, installPrompt } from '../test/pwaFakes'

afterEach(() => {
  resetPwaState()
  vi.useRealTimers()
})

describe('install', () => {
  it('is unavailable without the browser prompt', () => {
    startInstallWatch(fakeWindow(ANDROID))

    expect(installOption()).toBe('none')
  })

  it('becomes available when the browser offers it', () => {
    const win = fakeWindow(ANDROID)
    startInstallWatch(win)
    const event = installPrompt('accepted')

    win.dispatchEvent(event)

    expect(event.defaultPrevented).toBe(true)
    expect(installOption()).toBe('prompt')
  })

  it('accepting hides the install option', async () => {
    const win = fakeWindow(ANDROID)
    startInstallWatch(win)
    const event = installPrompt('accepted')
    win.dispatchEvent(event)

    await expect(promptInstall()).resolves.toBe(true)

    expect(event.prompt).toHaveBeenCalledTimes(1)
    expect(installOption()).toBe('none')
  })

  it('declining hides the option until the browser offers it again', async () => {
    const win = fakeWindow(ANDROID)
    startInstallWatch(win)
    win.dispatchEvent(installPrompt('dismissed'))

    await expect(promptInstall()).resolves.toBe(false)
    expect(installOption()).toBe('none')

    win.dispatchEvent(installPrompt('accepted'))
    expect(installOption()).toBe('prompt')
  })

  it('hides the option once the app is installed', () => {
    const win = fakeWindow(ANDROID)
    startInstallWatch(win)
    win.dispatchEvent(installPrompt('accepted'))

    win.dispatchEvent(new Event('appinstalled'))

    expect(installOption()).toBe('none')
  })

  it('gives instructions on an iPhone outside the app', () => {
    startInstallWatch(fakeWindow(IPHONE))

    expect(installOption()).toBe('ios')
  })

  it('hides install when already opened as an app, even on an iPhone', () => {
    startInstallWatch(fakeWindow(IPHONE, { standalone: true }))
    expect(installOption()).toBe('none')

    resetPwaState()
    startInstallWatch(fakeWindow(ANDROID, { displayStandalone: true }))
    expect(installOption()).toBe('none')
  })

  it('stops listening when the watch ends', () => {
    const win = fakeWindow(ANDROID)
    const stop = startInstallWatch(win)

    stop()
    win.dispatchEvent(installPrompt('accepted'))

    expect(installOption()).toBe('none')
  })
})

describe('update', () => {
  it('is ready once marked and applies the new version', async () => {
    const apply = vi.fn(async () => undefined)
    expect(updateReady()).toBe(false)

    markUpdateReady(apply)
    expect(updateReady()).toBe(true)

    await applyUpdate()
    expect(apply).toHaveBeenCalledTimes(1)
  })

  it('reloads once when the new version takes over the page', () => {
    const container = new EventTarget()
    const reload = vi.fn()

    reloadWhenNewVersionTakesOver(container, reload)
    container.dispatchEvent(new Event('controllerchange'))
    container.dispatchEvent(new Event('controllerchange'))

    expect(reload).toHaveBeenCalledTimes(1)
  })

  it('reloads anyway when another tab already switched to the new version', () => {
    vi.useFakeTimers()
    const container = new EventTarget()
    const reload = vi.fn()

    reloadWhenNewVersionTakesOver(container, reload)
    vi.advanceTimersByTime(3999)
    expect(reload).not.toHaveBeenCalled()
    vi.advanceTimersByTime(1)
    expect(reload).toHaveBeenCalledTimes(1)

    container.dispatchEvent(new Event('controllerchange'))
    vi.advanceTimersByTime(10_000)
    expect(reload).toHaveBeenCalledTimes(1)
  })

  it('checks for a new version every hour and when the page becomes visible', () => {
    vi.useFakeTimers()
    const registration = { update: vi.fn(async () => undefined) }
    const doc = Object.assign(new EventTarget(), { visibilityState: 'hidden' as DocumentVisibilityState })
    watchForUpdates(registration, doc)

    vi.advanceTimersByTime(60 * 60 * 1000)
    expect(registration.update).toHaveBeenCalledTimes(1)

    doc.dispatchEvent(new Event('visibilitychange'))
    expect(registration.update).toHaveBeenCalledTimes(1)

    doc.visibilityState = 'visible'
    doc.dispatchEvent(new Event('visibilitychange'))
    expect(registration.update).toHaveBeenCalledTimes(2)
  })

  it('ignores a failed check while offline', async () => {
    vi.useFakeTimers()
    const registration = { update: vi.fn(async () => { throw new TypeError('Failed to fetch') }) }
    const doc = Object.assign(new EventTarget(), { visibilityState: 'visible' as DocumentVisibilityState })
    watchForUpdates(registration, doc)

    doc.dispatchEvent(new Event('visibilitychange'))
    await vi.runOnlyPendingTimersAsync()

    expect(registration.update).toHaveBeenCalled()
  })
})
