import { useCallback, useMemo, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { ConfirmAction } from '../../components/ConfirmAction'
import { FormAlert } from '../../components/FormAlert'
import { FormField } from '../../components/FormField'
import { SelectField } from '../../components/SelectField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { formatInstantDate } from '../../services/dates'
import { createSharingApi, type SharingApi } from '../../services/sharingApi'
import type { SharingInvitation, SharingMembers, SharingPerson, TenantRole } from '../../services/types'
import { ROLE_LABELS, initialsOf } from './sharingLabels'
import styles from './Sharing.module.css'

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

/** /compartilhar: as pessoas do espaço, os convites e o convite novo (docs/architecture.md §10.14, RN-120 a RN-124). */
export function SharePage() {
  const { api, activeTenant } = useAuth()
  const sharingApi = useMemo(() => createSharingApi(api), [api])
  const load = useCallback(() => sharingApi.list(), [sharingApi])
  const { state, reload } = useTenantData(load)
  const [error, setError] = useState<FormError | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  /** Executa uma ação da tela: mostra o aviso ou o erro e recarrega a lista. */
  const run = useCallback(async (action: () => Promise<unknown>, done?: string) => {
    setError(null)
    setNotice(null)
    try {
      await action()
      if (done) setNotice(done)
    } catch (failure) {
      setError(toFormError(failure))
    }
    reload()
  }, [reload])

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <div>
          <h1 className={ui.title}>Compartilhar</h1>
          {activeTenant && <p className={ui.muted}>{activeTenant.name}</p>}
        </div>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando pessoas…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {error && <FormAlert title={error.title} detail={error.detail} />}
      {notice && <p className={ui.notice} role="status">{notice}</p>}
      {state.status === 'ready' && (
        <ShareView members={state.data} sharingApi={sharingApi} run={run} />
      )}
    </div>
  )
}

type Run = (action: () => Promise<unknown>, done?: string) => Promise<void>

function ShareView({ members, sharingApi, run }: { members: SharingMembers; sharingApi: SharingApi; run: Run }) {
  const manager = members.yourRole === 'OWNER' || members.yourRole === 'ADMIN'
  return (
    <>
      <section className={ui.card} aria-labelledby="pessoas-titulo">
        <h2 id="pessoas-titulo" className={ui.subtitle}>Pessoas</h2>
        <p className={ui.muted}>Todos veem e lançam tudo deste espaço. Dono e administradores também gerenciam as pessoas.</p>
        <ul className={styles.list} aria-label="Pessoas">
          {members.people.map((person) => (
            <PersonRow key={person.id} person={person} yourRole={members.yourRole} sharingApi={sharingApi} run={run} />
          ))}
        </ul>
      </section>

      {manager && members.pending.length > 0 && (
        <section className={ui.card} aria-labelledby="convites-titulo">
          <h2 id="convites-titulo" className={ui.subtitle}>Convites pendentes</h2>
          <ul className={styles.list} aria-label="Convites pendentes">
            {members.pending.map((invitation) => (
              <InvitationRow key={invitation.id} invitation={invitation} sharingApi={sharingApi} run={run} />
            ))}
          </ul>
        </section>
      )}

      {manager && <InviteForm sharingApi={sharingApi} run={run} />}

      {members.yourRole !== 'OWNER' && <LeaveSpace sharingApi={sharingApi} />}
    </>
  )
}

function PersonRow({ person, yourRole, sharingApi, run }:
  { person: SharingPerson; yourRole: TenantRole; sharingApi: SharingApi; run: Run }) {
  const online = useOnlineStatus()
  const [confirming, setConfirming] = useState(false)
  const busy = useRef(false)
  const canChangeRole = yourRole === 'OWNER' && person.role !== 'OWNER'
  const canRemove = !person.you && person.role !== 'OWNER'
    && (yourRole === 'OWNER' || (yourRole === 'ADMIN' && person.role === 'MEMBER'))

  async function act(action: () => Promise<unknown>, done?: string) {
    if (busy.current) return
    busy.current = true
    await run(action, done)
    busy.current = false
  }

  return (
    <li className={styles.row}>
      <span className={styles.avatar} aria-hidden="true">{initialsOf(person.name)}</span>
      <span className={styles.info}>
        <span className={styles.name}>{person.name}</span>
        <span className={styles.meta}>{person.email}</span>
      </span>
      <span className={styles.end}>
        {canChangeRole ? (
          <select className={styles.roleSelect} aria-label={`Papel de ${person.name}`} value={person.role}
            disabled={!online}
            onChange={(e) => act(() => sharingApi.changeRole(person.id, e.target.value as TenantRole),
              `${person.name} agora é ${ROLE_LABELS[e.target.value as TenantRole].toLowerCase()}.`)}>
            <option value="ADMIN">Administrador</option>
            <option value="MEMBER">Membro</option>
          </select>
        ) : (
          <span className={styles.tag}>{ROLE_LABELS[person.role]}</span>
        )}
        {person.you && <span className={styles.you}>Você</span>}
        {canRemove && !confirming && (
          <button type="button" className={ui.danger} aria-label={`Remover ${person.name}`} disabled={!online}
            onClick={() => setConfirming(true)}>Remover</button>
        )}
      </span>
      {canRemove && confirming && (
        <div className={styles.confirm} role="group" aria-label={`Remover ${person.name}`}>
          <p className={ui.muted}>{person.name} perde o acesso a este espaço na hora. O que lançou continua aqui.</p>
          <div className={ui.actions}>
            <button type="button" className={ui.dangerSolid} disabled={!online}
              onClick={() => act(() => sharingApi.remove(person.id), `${person.name} saiu do espaço.`)}>
              Confirmar remoção
            </button>
            <button type="button" className={ui.secondary} onClick={() => setConfirming(false)}>Voltar</button>
          </div>
        </div>
      )}
    </li>
  )
}

function InvitationRow({ invitation, sharingApi, run }: { invitation: SharingInvitation; sharingApi: SharingApi; run: Run }) {
  const online = useOnlineStatus()
  return (
    <li className={styles.row}>
      <span className={styles.info}>
        <span className={styles.name}>{invitation.email}</span>
        <span className={styles.meta}>
          {ROLE_LABELS[invitation.role]} · {invitation.expired ? 'Vencido' : `vence ${formatInstantDate(invitation.expiresAt)}`}
        </span>
      </span>
      <span className={styles.end}>
        <button type="button" className={ui.secondary} aria-label={`Reenviar convite para ${invitation.email}`}
          disabled={!online}
          onClick={() => run(() => sharingApi.resend(invitation.id), `Convite reenviado para ${invitation.email}.`)}>
          Reenviar
        </button>
        <button type="button" className={ui.danger} aria-label={`Cancelar convite para ${invitation.email}`}
          disabled={!online}
          onClick={() => run(() => sharingApi.revoke(invitation.id), `Convite para ${invitation.email} cancelado.`)}>
          Cancelar
        </button>
      </span>
    </li>
  )
}

function InviteForm({ sharingApi, run }: { sharingApi: SharingApi; run: Run }) {
  const online = useOnlineStatus()
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<TenantRole>('MEMBER')
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const typed = email.trim()
    if (!typed) return setFieldErrors({ email: 'Informe o e-mail.' })
    if (!EMAIL.test(typed)) return setFieldErrors({ email: 'Informe um e-mail válido.' })
    setFieldErrors({})
    setBusy(true)
    let failed = false
    await run(async () => {
      try {
        await sharingApi.invite(typed, role)
      } catch (error) {
        const fields = fieldErrorsOf(error)
        if (Object.keys(fields).length > 0) {
          failed = true
          setFieldErrors(fields)
          return
        }
        throw error
      }
    }, `Convite enviado para ${typed}.`)
    if (!failed) setEmail('')
    setBusy(false)
  }

  return (
    <section className={ui.card} aria-labelledby="convidar-titulo">
      <h2 id="convidar-titulo" className={ui.subtitle}>Convidar</h2>
      <p className={ui.muted}>A pessoa recebe um link por e-mail, válido por 7 dias. Sem conta, ela cria uma com esse e-mail.</p>
      <form className={styles.invite} onSubmit={handleSubmit} noValidate>
        <FormField label="E-mail" type="email" value={email} onChange={(e) => setEmail(e.target.value)} maxLength={255}
          placeholder="nome@exemplo.com" error={fieldErrors.email} autoComplete="off" />
        <SelectField label="Papel" value={role} onChange={(e) => setRole(e.target.value as TenantRole)}
          error={fieldErrors.role}>
          <option value="MEMBER">Membro</option>
          <option value="ADMIN">Administrador</option>
        </SelectField>
        <button type="submit" className={ui.primary} disabled={!online || busy}>Convidar</button>
      </form>
    </section>
  )
}

/** Quem não é dono sai do espaço e vai para outro espaço seu (RN-124). */
function LeaveSpace({ sharingApi }: { sharingApi: SharingApi }) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { reloadTenants } = useAuth()
  const [error, setError] = useState<FormError | null>(null)

  async function leave() {
    try {
      await sharingApi.leave()
      await reloadTenants()
      navigate('/', { replace: true })
    } catch (failure) {
      setError(toFormError(failure))
    }
  }

  return (
    <div className={ui.dangerZone}>
      {error && <FormAlert title={error.title} detail={error.detail} />}
      <ConfirmAction label="Sair do espaço" confirmLabel="Confirmar saída" disabled={!online}
        message="Você perde o acesso a este espaço. Para voltar, precisa de um convite novo." onConfirm={leave} />
    </div>
  )
}
