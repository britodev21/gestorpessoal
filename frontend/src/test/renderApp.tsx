import { render } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { AppRoutes } from '../App'
import { AuthProvider } from '../contexts/AuthContext'
import { fakeApi, json, sessionResponse, type Handler } from './fakeApi'

export const TENANT = { tenantId: 't1', name: 'Finanças de Ana', role: 'OWNER', timezone: 'America/Campo_Grande' } as const

/**
 * Renderiza a aplicação em {@code path} com a sessão restaurada (usuário Ana, espaço t1). As rotas
 * da fase são respondidas por {@code handler}; o resto segue o padrão de {@link fakeApi}.
 */
export function renderApp(path: string, handler: Handler = () => undefined) {
  const fetchMock = fakeApi((requestPath, init) => {
    const response = handler(requestPath, init)
    if (response) return response
    if (requestPath === '/auth/refresh') return json(200, sessionResponse)
    if (requestPath === '/me/tenants') return json(200, [TENANT])
    return undefined
  })
  render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <AppRoutes />
      </AuthProvider>
    </MemoryRouter>,
  )
  return fetchMock
}

/** Corpo JSON de uma chamada capturada pelo fetch falso. */
export function bodyOf(init: RequestInit | undefined): unknown {
  return init?.body ? JSON.parse(String(init.body)) : undefined
}
