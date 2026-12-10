import type { ApiClient } from './apiClient'
import type { InvitationPreview, SharingInvitation, SharingMembers, SharingPerson, TenantMembership, TenantRole } from './types'

/** Pessoas e convites do espaço ativo, e o aceite pelo link, sem espaço ativo (docs/architecture.md §10.14). */
export function createSharingApi(client: ApiClient) {
  const send = <T>(path: string, method: string, body?: unknown, tenant = true) =>
    client.request<T>(path, { method, tenant, ...(body === undefined ? {} : { body: JSON.stringify(body) }) })
  return {
    list: () => client.request<SharingMembers>('/members', { tenant: true }),
    invite: (email: string, role: TenantRole) => send<SharingInvitation>('/invitations', 'POST', { email, role }),
    resend: (id: string) => send<SharingInvitation>(`/invitations/${id}/resend`, 'POST'),
    revoke: (id: string) => send<SharingInvitation>(`/invitations/${id}/revoke`, 'POST'),
    changeRole: (id: string, role: TenantRole) => send<SharingPerson>(`/members/${id}`, 'PATCH', { role }),
    remove: (id: string) => send<SharingPerson>(`/members/${id}/remove`, 'POST'),
    leave: () => send<void>('/members/leave', 'POST'),
    lookup: (token: string) => send<InvitationPreview>('/me/invitations/lookup', 'POST', { token }, false),
    accept: (token: string) => send<TenantMembership>('/me/invitations/accept', 'POST', { token }, false),
  }
}

export type SharingApi = ReturnType<typeof createSharingApi>
