import type { TenantRole } from '../../services/types'

export const ROLE_LABELS: Record<TenantRole, string> = {
  OWNER: 'Dono',
  ADMIN: 'Administrador',
  MEMBER: 'Membro',
}

/** "Ana Souza" → "AS": as iniciais do primeiro e do último nome. */
export function initialsOf(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean)
  if (parts.length === 0) return ''
  const last = parts.length > 1 ? parts[parts.length - 1][0] : ''
  return `${parts[0][0]}${last}`.toUpperCase()
}
