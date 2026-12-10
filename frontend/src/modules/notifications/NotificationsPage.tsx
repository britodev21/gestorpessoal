import { CalendarClock, CreditCard, Gauge, type LucideIcon } from 'lucide-react'
import { useCallback, useMemo, useState } from 'react'
import { Link } from 'react-router'
import { toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { formatInstantDate } from '../../services/dates'
import { createNotificationApi, type NotificationApi } from '../../services/notificationApi'
import type { AppNotification, NotificationType } from '../../services/types'
import styles from './Notifications.module.css'

const ICONS: Record<NotificationType, LucideIcon> = {
  DUE_SOON: CalendarClock,
  DUE_TODAY: CalendarClock,
  OVERDUE: CalendarClock,
  INVOICE_DUE: CreditCard,
  INVOICE_SUMMARY: CreditCard,
  SPENDING_LIMIT: Gauge,
}

/** /notificacoes: os avisos novos e os anteriores (docs/architecture.md §10.15, RN-137). */
export function NotificationsPage() {
  const { api, activeTenant } = useAuth()
  const online = useOnlineStatus()
  const notificationApi = useMemo(() => createNotificationApi(api), [api])
  const load = useCallback(() => notificationApi.inbox(), [notificationApi])
  const { state, reload } = useTenantData(load)
  const [error, setError] = useState<FormError | null>(null)

  async function readAll() {
    setError(null)
    try {
      await notificationApi.readAll()
      reload()
    } catch (failure) {
      setError(toFormError(failure))
    }
  }

  const items = state.status === 'ready' ? state.data.items : []
  const fresh = items.filter((item) => !item.read)
  const earlier = items.filter((item) => item.read)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Notificações</h1>
        <Link to="/notificacoes/preferencias" className={ui.secondary}>Preferências</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando avisos…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {error && <FormAlert title={error.title} detail={error.detail} />}

      {state.status === 'ready' && items.length === 0 && (
        <section className={`${ui.card} ${ui.empty}`}>
          <p className={ui.muted}>Nenhum aviso por enquanto.</p>
          <p className={ui.muted}>
            Os avisos de vencimento, o resumo da fatura e os alertas de limite aparecem aqui todo dia de manhã.
          </p>
        </section>
      )}

      {fresh.length > 0 && (
        <section className={ui.card} aria-labelledby="novas-titulo">
          <div className={styles.sectionHeader}>
            <h2 id="novas-titulo" className={ui.subtitle}>Novas</h2>
            <button type="button" className={ui.secondary} onClick={readAll} disabled={!online}>
              Marcar todas como lidas
            </button>
          </div>
          <NoticeList label="Novas" items={fresh} notificationApi={notificationApi}
            timeZone={activeTenant?.timezone} />
        </section>
      )}

      {earlier.length > 0 && (
        <section className={ui.card} aria-labelledby="anteriores-titulo">
          <h2 id="anteriores-titulo" className={ui.subtitle}>Anteriores</h2>
          <NoticeList label="Anteriores" items={earlier} notificationApi={notificationApi}
            timeZone={activeTenant?.timezone} />
        </section>
      )}
    </div>
  )
}

function NoticeList({ label, items, notificationApi, timeZone }:
  { label: string; items: AppNotification[]; notificationApi: NotificationApi; timeZone?: string }) {
  return (
    <ul className={styles.list} aria-label={label}>
      {items.map((item) => {
        const Icon = ICONS[item.type]
        const content = (
          <>
            <span className={styles.icon} aria-hidden="true"><Icon size={18} /></span>
            <span className={styles.text}>
              <span className={item.read ? styles.title : `${styles.title} ${styles.unread}`}>{item.title}</span>
              {item.body && <span className={styles.body}>{item.body}</span>}
              <span className={styles.date}>{formatInstantDate(item.createdAt, timeZone)}</span>
            </span>
          </>
        )
        return (
          <li key={item.id} className={styles.item}>
            {item.link ? (
              <Link to={item.link} className={styles.row}
                onClick={() => { if (!item.read) void notificationApi.read(item.id).catch(() => undefined) }}>
                {content}
              </Link>
            ) : (
              <div className={styles.row}>{content}</div>
            )}
          </li>
        )
      })}
    </ul>
  )
}
