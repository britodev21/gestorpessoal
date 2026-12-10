import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider } from '../contexts/AuthContext'
import { delayed, fakeApi, json, type Handler } from '../test/fakeApi'
import { LoginPage } from './LoginPage'

function renderPage(handler?: Handler) {
  fakeApi(handler)
  render(
    <MemoryRouter initialEntries={['/entrar']}>
      <AuthProvider>
        <LoginPage />
      </AuthProvider>
    </MemoryRouter>,
  )
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('LoginPage', () => {
  it('shows the API detail on invalid credentials', async () => {
    renderPage((path) => path === '/auth/login'
      ? json(401, { title: 'E-mail ou senha inválidos', detail: 'Confira o e-mail e a senha e tente novamente.' })
      : undefined)
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('E-mail'), 'ana@x.com')
    await user.type(screen.getByLabelText('Senha'), 'senha-errada')
    await user.click(screen.getByRole('button', { name: 'Entrar' }))

    expect(await screen.findByText('E-mail ou senha inválidos')).toBeInTheDocument()
    expect(screen.getByText('Confira o e-mail e a senha e tente novamente.')).toBeInTheDocument()
  })

  it('marks the submit button as busy while signing in', async () => {
    renderPage((path) => path === '/auth/login' ? delayed(json(401, { title: 'E-mail ou senha inválidos' })) : undefined)
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('E-mail'), 'ana@x.com')
    await user.type(screen.getByLabelText('Senha'), 'senha-qualquer')
    const button = screen.getByRole('button', { name: 'Entrar' })
    expect(button).not.toHaveAttribute('aria-busy')
    await user.click(button)

    expect(await screen.findByRole('button', { name: 'Entrando…' })).toHaveAttribute('aria-busy', 'true')
    expect(await screen.findByRole('button', { name: 'Entrar' })).not.toHaveAttribute('aria-busy')
  })

  it('disables submit while offline', async () => {
    vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(false)

    renderPage()

    expect(await screen.findByRole('button', { name: 'Entrar' })).toBeDisabled()
  })
})
