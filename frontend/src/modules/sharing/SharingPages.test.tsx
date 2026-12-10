import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, sessionResponse } from '../../test/fakeApi'
import { bodyOf, renderApp, TENANT } from '../../test/renderApp'
import type { InvitationPreview, SharingMembers } from '../../services/types'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  localStorage.clear()
})

const ana = { id: 'm1', userId: 'u1', name: 'Ana Souza', email: 'ana@x.com', role: 'OWNER' as const, you: true }
const bruno = { id: 'm2', userId: 'u2', name: 'Bruno Lima', email: 'bruno@x.com', role: 'MEMBER' as const, you: false }
const carla = { id: 'i1', email: 'carla@x.com', role: 'MEMBER' as const, expiresAt: '2027-01-22T15:00:00Z', expired: false }

const asOwner: SharingMembers = { yourRole: 'OWNER', people: [ana, bruno], pending: [carla] }

function sharing(members: SharingMembers, onWrite: (path: string, init?: RequestInit) => Response | undefined = () => undefined) {
  return (path: string, init?: RequestInit) => {
    if (init?.method && init.method !== 'GET') return onWrite(path, init)
    if (path === '/members') return json(200, members)
    return undefined
  }
}

describe('SharePage (/compartilhar)', () => {
  it('shows the people, the pending invitations and the menu entry', async () => {
    renderApp('/compartilhar', sharing(asOwner))

    const people = await screen.findByRole('list', { name: 'Pessoas' })
    const rows = within(people).getAllByRole('listitem')
    expect(rows[0]).toHaveTextContent('Ana Souza')
    expect(rows[0]).toHaveTextContent('ana@x.com')
    expect(rows[0]).toHaveTextContent('Dono')
    expect(rows[0]).toHaveTextContent('Você')
    expect(within(rows[0]).queryByRole('button')).not.toBeInTheDocument()
    expect(within(rows[1]).getByLabelText('Papel de Bruno Lima')).toHaveValue('MEMBER')
    expect(within(rows[1]).getByRole('button', { name: 'Remover Bruno Lima' })).toBeInTheDocument()

    const pending = screen.getByRole('list', { name: 'Convites pendentes' })
    expect(pending).toHaveTextContent('carla@x.com')
    expect(pending).toHaveTextContent('Membro')
    expect(pending).toHaveTextContent('vence 22/01/2027')
    expect(within(pending).getByRole('button', { name: 'Reenviar convite para carla@x.com' })).toBeInTheDocument()
    expect(within(pending).getByRole('button', { name: 'Cancelar convite para carla@x.com' })).toBeInTheDocument()

    expect(screen.getAllByRole('link', { name: 'Compartilhar' })[0]).toHaveAttribute('aria-current', 'page')
    expect(screen.queryByRole('button', { name: 'Sair do espaço' })).not.toBeInTheDocument()
  })

  it('invites by e-mail with a role', async () => {
    const user = userEvent.setup()
    const fetchMock = renderApp('/compartilhar', sharing(asOwner, (path) =>
      path === '/invitations' ? json(201, { ...carla, id: 'i2', email: 'dani@x.com', role: 'ADMIN' }) : undefined))

    await user.type(await screen.findByLabelText('E-mail'), 'dani@x.com')
    await user.selectOptions(screen.getByLabelText('Papel'), 'ADMIN')
    await user.click(screen.getByRole('button', { name: 'Convidar' }))

    expect(await screen.findByText('Convite enviado para dani@x.com.')).toBeInTheDocument()
    const call = fetchMock.mock.calls.find(([url, init]) => String(url).endsWith('/invitations') && init?.method === 'POST')
    expect(bodyOf(call?.[1])).toEqual({ email: 'dani@x.com', role: 'ADMIN' })
    expect(screen.getByLabelText('E-mail')).toHaveValue('')
  })

  it('asks for a valid e-mail before inviting', async () => {
    const user = userEvent.setup()
    renderApp('/compartilhar', sharing(asOwner))

    await user.click(await screen.findByRole('button', { name: 'Convidar' }))

    expect(await screen.findByText('Informe o e-mail.')).toBeInTheDocument()
  })

  it('changes the role, removes a person and handles the invitations', async () => {
    const user = userEvent.setup()
    const fetchMock = renderApp('/compartilhar', sharing(asOwner, (path) => {
      if (path === '/members/m2') return json(200, { ...bruno, role: 'ADMIN' })
      if (path === '/members/m2/remove') return json(200, bruno)
      if (path === '/invitations/i1/resend') return json(200, carla)
      if (path === '/invitations/i1/revoke') return json(200, carla)
      return undefined
    }))

    await user.selectOptions(await screen.findByLabelText('Papel de Bruno Lima'), 'ADMIN')
    await user.click(screen.getByRole('button', { name: 'Reenviar convite para carla@x.com' }))
    expect(await screen.findByText('Convite reenviado para carla@x.com.')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Cancelar convite para carla@x.com' }))
    await user.click(screen.getByRole('button', { name: 'Remover Bruno Lima' }))
    await user.click(screen.getByRole('button', { name: 'Confirmar remoção' }))

    await waitFor(() => {
      const paths = fetchMock.mock.calls.filter(([, init]) => init?.method && init.method !== 'GET')
        .map(([url, init]) => `${init?.method} ${String(url).replace(/^.*\/api\/v1/, '')}`)
      expect(paths).toEqual(expect.arrayContaining(['PATCH /members/m2', 'POST /invitations/i1/resend',
        'POST /invitations/i1/revoke', 'POST /members/m2/remove']))
    })
    const patch = fetchMock.mock.calls.find(([url, init]) => String(url).endsWith('/members/m2') && init?.method === 'PATCH')
    expect(bodyOf(patch?.[1])).toEqual({ role: 'ADMIN' })
  })

  it('a member sees the people, cannot manage them and can leave', async () => {
    const user = userEvent.setup()
    const asMember: SharingMembers = { yourRole: 'MEMBER', people: [{ ...ana, you: false }, { ...bruno, you: true }], pending: [] }
    const fetchMock = renderApp('/compartilhar', sharing(asMember, (path) =>
      path === '/members/leave' ? new Response(null, { status: 204 }) : undefined))

    await screen.findByRole('list', { name: 'Pessoas' })
    expect(screen.queryByRole('button', { name: 'Convidar' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Remover/ })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Papel de Ana Souza')).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Sair do espaço' }))
    await user.click(screen.getByRole('button', { name: 'Confirmar saída' }))

    await waitFor(() => expect(fetchMock.mock.calls.some(([url, init]) =>
      String(url).endsWith('/members/leave') && init?.method === 'POST')).toBe(true))
    expect(await screen.findByRole('heading', { level: 1, name: /Visão geral|Olá/ })).toBeInTheDocument()
  })
})

const preview: InvitationPreview = {
  tenantName: 'Casa dos Lima', inviterName: 'Bruno Lima', role: 'MEMBER', email: 'ana@x.com',
  expiresAt: '2027-01-22T15:00:00Z', forYou: true,
}
const casa = { tenantId: 't2', name: 'Casa dos Lima', role: 'MEMBER', timezone: 'America/Campo_Grande' }

describe('InvitationPage (/convites/:token)', () => {
  it('shows who invited and joins the space as the active one', async () => {
    const user = userEvent.setup()
    let joined = false
    const fetchMock = renderApp('/convites/tok123', (path, init) => {
      if (path === '/me/invitations/lookup') return json(200, preview)
      if (path === '/me/invitations/accept') {
        joined = true
        return json(200, casa)
      }
      if (path === '/me/tenants' && joined) return json(200, [TENANT, casa])
      return init ? undefined : undefined
    })

    expect(await screen.findByText('Bruno Lima convidou você para o espaço Casa dos Lima como membro.'))
      .toBeInTheDocument()
    const lookup = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/me/invitations/lookup'))
    expect(bodyOf(lookup?.[1])).toEqual({ token: 'tok123' })

    await user.click(screen.getByRole('button', { name: 'Aceitar convite' }))

    await waitFor(() => expect(localStorage.getItem('gp.tenantId')).toBe('t2'))
    const accept = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/me/invitations/accept'))
    expect(bodyOf(accept?.[1])).toEqual({ token: 'tok123' })
  })

  it('does not offer to accept an invitation for another e-mail', async () => {
    renderApp('/convites/tok123', (path) =>
      path === '/me/invitations/lookup' ? json(200, { ...preview, email: 'carla@x.com', forYou: false }) : undefined)

    expect(await screen.findByText(/Este convite é para carla@x\.com\. Você entrou como ana@x\.com\./))
      .toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Aceitar convite' })).not.toBeInTheDocument()
  })

  it('explains an expired invitation', async () => {
    renderApp('/convites/tok123', (path) => path === '/me/invitations/lookup'
      ? json(409, { title: 'Convite vencido', detail: 'O convite venceu. Peça um novo.', status: 409 }) : undefined)

    expect(await screen.findByText('O convite venceu. Peça um novo.')).toBeInTheDocument()
  })

  it('sends who is not logged in to the login and back to the invitation', async () => {
    const user = userEvent.setup()
    let loggedIn = false
    renderApp('/convites/tok123', (path) => {
      if (path === '/auth/refresh' && !loggedIn) return json(401, { title: 'Sessão expirada', status: 401 })
      if (path === '/auth/login') {
        loggedIn = true
        return json(200, sessionResponse)
      }
      if (path === '/me/invitations/lookup') return json(200, preview)
      return undefined
    })

    expect(await screen.findByRole('link', { name: 'Criar conta' }))
      .toHaveAttribute('href', '/cadastro?voltar=%2Fconvites%2Ftok123')
    await user.type(screen.getByLabelText('E-mail'), 'ana@x.com')
    await user.type(screen.getByLabelText('Senha'), 'segredo123')
    await user.click(screen.getByRole('button', { name: 'Entrar' }))

    expect(await screen.findByText('Bruno Lima convidou você para o espaço Casa dos Lima como membro.'))
      .toBeInTheDocument()
  })
})
