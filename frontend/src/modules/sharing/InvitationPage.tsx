import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { createSharingApi } from '../../services/sharingApi'
import type { InvitationPreview } from '../../services/types'
import { ROLE_LABELS } from './sharingLabels'
import styles from './Sharing.module.css'

type State = { status: 'loading' } | { status: 'ready'; preview: InvitationPreview } | { status: 'error'; error: FormError }

/** /convites/:token: quem convidou, para qual espaço e o aceite (docs/architecture.md §10.14, RN-121). */
export function InvitationPage() {
  const { token = '' } = useParams()
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { api, user, reloadTenants } = useAuth()
  const sharingApi = useMemo(() => createSharingApi(api), [api])
  const [state, setState] = useState<State>({ status: 'loading' })
  const [acceptError, setAcceptError] = useState<FormError | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => {
    sharingApi.lookup(token)
      .then((preview) => setState({ status: 'ready', preview }))
      .catch((error: unknown) => setState({ status: 'error', error: toFormError(error) }))
  }, [sharingApi, token])

  useEffect(load, [load])

  async function accept() {
    setBusy(true)
    setAcceptError(null)
    try {
      const membership = await sharingApi.accept(token)
      await reloadTenants(membership.tenantId)
      navigate('/', { replace: true })
    } catch (error) {
      setAcceptError(toFormError(error))
      setBusy(false)
    }
  }

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Convite</h1>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando convite…</p>}
      {state.status === 'error' && (
        <>
          <FormAlert title={state.error.title} detail={state.error.detail} />
          <Link to="/">Ir para a visão geral</Link>
        </>
      )}
      {state.status === 'ready' && (
        <section className={`${ui.card} ${styles.invitation}`}>
          <p className={styles.lead}>
            {state.preview.inviterName} convidou você para o espaço {state.preview.tenantName} como{' '}
            {ROLE_LABELS[state.preview.role].toLowerCase()}.
          </p>
          <p className={ui.muted}>
            Aceitando, você vê e lança as contas, movimentações e previstos desse espaço. Seus outros espaços continuam
            como estão.
          </p>
          {acceptError && <FormAlert title={acceptError.title} detail={acceptError.detail} />}
          {state.preview.forYou ? (
            <div className={`${ui.actions} ${styles.acceptRow}`}>
              <button type="button" className={ui.primary} onClick={accept} disabled={!online || busy}>
                Aceitar convite
              </button>
              <Link to="/">Agora não</Link>
            </div>
          ) : (
            <p className={ui.notice}>
              Este convite é para {state.preview.email}. Você entrou como {user?.email}. Saia e entre com a conta do
              e-mail convidado.
            </p>
          )}
        </section>
      )}
    </div>
  )
}
