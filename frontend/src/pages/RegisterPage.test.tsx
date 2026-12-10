import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider } from '../contexts/AuthContext'
import { callsTo, fakeApi, json, type Handler } from '../test/fakeApi'
import { RegisterPage } from './RegisterPage'

function renderPage(handler?: Handler) {
  const fetchMock = fakeApi(handler)
  render(
    <MemoryRouter initialEntries={['/cadastro']}>
      <AuthProvider>
        <RegisterPage />
      </AuthProvider>
    </MemoryRouter>,
  )
  return fetchMock
}

async function fillForm(password: string, confirmation: string, email = 'ana@x.com') {
  const user = userEvent.setup()
  await user.type(await screen.findByLabelText('Nome'), 'Ana Souza')
  await user.type(screen.getByLabelText('E-mail'), email)
  await user.type(screen.getByLabelText('Senha'), password)
  await user.type(screen.getByLabelText('Confirmar senha'), confirmation)
  await user.click(screen.getByRole('button', { name: 'Criar conta' }))
}

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('RegisterPage', () => {
  it('shows an error when password has fewer than 8 characters', async () => {
    const fetchMock = renderPage()

    await fillForm('1234567', '1234567')

    expect(await screen.findByText('Use pelo menos 8 caracteres.')).toBeInTheDocument()
    expect(callsTo(fetchMock, '/auth/register')).toHaveLength(0)
  })

  it('shows an error when confirmation does not match', async () => {
    renderPage()

    await fillForm('segredo123', 'segredo124')

    expect(await screen.findByText('As senhas não conferem.')).toBeInTheDocument()
  })

  it('shows field errors returned by the API', async () => {
    renderPage((path) => path === '/auth/register'
      ? json(400, { title: 'Dados inválidos', detail: 'Verifique os campos destacados.', errors: { email: 'E-mail inválido.' } })
      : undefined)

    await fillForm('segredo123', 'segredo123', 'nao-e-email')

    expect(await screen.findByText('E-mail inválido.')).toBeInTheDocument()
  })
})
