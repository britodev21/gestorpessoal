import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it } from 'vitest'
import { resetPwaState, startInstallWatch } from '../services/pwa'
import { ANDROID, IPHONE, fakeWindow, installPrompt } from '../test/pwaFakes'
import { InstallApp } from './InstallApp'

afterEach(() => {
  act(() => resetPwaState())
})

describe('InstallApp', () => {
  it('shows nothing when the app cannot be installed', () => {
    startInstallWatch(fakeWindow(ANDROID))

    const { container } = render(<InstallApp />)

    expect(container).toBeEmptyDOMElement()
  })

  it('opens the browser install prompt', async () => {
    const win = fakeWindow(ANDROID)
    startInstallWatch(win)
    const event = installPrompt('accepted')
    render(<InstallApp />)

    act(() => {
      win.dispatchEvent(event)
    })
    await userEvent.setup().click(screen.getByRole('button', { name: 'Instalar app' }))

    expect(event.prompt).toHaveBeenCalledTimes(1)
    expect(screen.queryByRole('button', { name: 'Instalar app' })).not.toBeInTheDocument()
  })

  it('shows the steps on an iPhone', async () => {
    startInstallWatch(fakeWindow(IPHONE))
    render(<InstallApp />)
    const button = screen.getByRole('button', { name: 'Instalar app' })
    expect(button).toHaveAttribute('aria-expanded', 'false')

    await userEvent.setup().click(button)

    expect(button).toHaveAttribute('aria-expanded', 'true')
    expect(screen.getByText(/toque em Compartilhar e depois em "Adicionar à Tela de Início"/)).toBeInTheDocument()
  })
})
