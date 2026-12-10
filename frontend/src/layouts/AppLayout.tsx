import {
  ArrowLeftRight, Bell, CalendarClock, ChartPie, Gem, House, LogOut, type LucideIcon, Menu, Plus, Tags, Users,
  Wallet,
} from 'lucide-react'
import { useEffect, useId, useRef, useState } from 'react'
import { Link, Outlet, useLocation, useNavigate } from 'react-router'
import { InstallApp } from '../components/InstallApp'
import { OfflineBanner } from '../components/OfflineBanner'
import { ThemeSwitch } from '../components/ThemeSwitch'
import { UpdateBanner } from '../components/UpdateBanner'
import { useAuth } from '../contexts/useAuth'
import { useOnlineStatus } from '../hooks/useOnlineStatus'
import { LAUNCH_EVENT, type LaunchOrigin } from '../services/launch'
import styles from './AppLayout.module.css'

interface Item {
  to: string
  label: string
  /** Rótulo do menu inferior do celular; o nome acessível continua o completo. */
  short: string
  icon: LucideIcon
  /** Outras rotas em que o item fica marcado (os cartões são contas, §12 item 72). */
  also?: string
  /** Só no desktop: no celular fica no "Mais" (decisão 92). */
  desktopOnly?: boolean
  /** Mostra o número de avisos não lidos (§10.15). */
  unread?: boolean
}

const ITEMS: Item[] = [
  { to: '/', label: 'Visão geral', short: 'Início', icon: House },
  { to: '/movimentacoes', label: 'Movimentações', short: 'Movim.', icon: ArrowLeftRight },
  { to: '/previstos', label: 'A pagar e receber', short: 'A pagar', icon: CalendarClock },
  { to: '/contas', label: 'Contas', short: 'Contas', icon: Wallet, also: '/cartoes' },
  // O Resumo é de uso eventual: no celular fica no "Mais" (decisão 154).
  { to: '/resumo', label: 'Resumo', short: 'Resumo', icon: ChartPie, desktopOnly: true },
  { to: '/categorias', label: 'Categorias', short: 'Categorias', icon: Tags, desktopOnly: true },
  { to: '/compartilhar', label: 'Compartilhar', short: 'Compartilhar', icon: Users, desktopOnly: true },
  { to: '/notificacoes', label: 'Notificações', short: 'Avisos', icon: Bell, desktopOnly: true, unread: true },
  { to: '/plano', label: 'Plano', short: 'Plano', icon: Gem, desktopOnly: true },
]

/** "Notificações, 2 não lidas": o nome do sino e do item do menu para quem usa leitor de tela. */
function unreadLabel(count: number): string {
  if (count === 0) return ''
  return count === 1 ? ', 1 não lida' : `, ${count} não lidas`
}

/** Quanto dura a decolagem da bolinha do "+" (§10.18): a animação mais longa do CSS, com folga. */
const LAUNCH_MS = 1100

/** Uma decolagem em curso: de onde a bolinha sai e se ela é o "+" do menu do celular. */
interface Launch {
  id: number
  x: number
  y: number
  fromFab: boolean
}

/** "Ana Souza" → "AS": as iniciais do primeiro e do último nome, para o avatar do menu. */
function initialsOf(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean)
  if (parts.length === 0) return ''
  const first = parts[0][0]
  const last = parts.length > 1 ? parts[parts.length - 1][0] : ''
  return `${first}${last}`.toUpperCase()
}

function isActive(item: Item, pathname: string): boolean {
  if (item.to === '/') return pathname === '/'
  const under = (base: string) => pathname === base || pathname.startsWith(`${base}/`)
  return under(item.to) || (item.also !== undefined && under(item.also))
}

/**
 * O esqueleto das telas logadas (§10.8): no desktop, o menu lateral com o usuário, os ícones, a chave de tema e o
 * "Sair" (decisão 98); no celular, o mesmo menu vira o menu inferior flutuante com o "+" no centro, e o "Mais" do
 * topo traz Categorias, Tema e Sair.
 */
export function AppLayout() {
  const { user, tenants, activeTenant, selectTenant, logout, api } = useAuth()
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const [loggingOut, setLoggingOut] = useState(false)
  const [logoutError, setLogoutError] = useState<string | null>(null)
  const { pathname } = useLocation()
  const [unread, setUnread] = useState(0)
  const fabRef = useRef<HTMLAnchorElement>(null)
  const launches = useRef(0)
  const [launch, setLaunch] = useState<Launch | null>(null)

  // Lançamento novo salvo: a bolinha do "+" decola (§10.18). No celular sai do "+" do menu; no desktop, que não
  // tem o "+", sai do Salvar. Quem pede menos movimento no sistema não vê.
  useEffect(() => {
    function onLaunch(event: Event) {
      const lessMotion = typeof window.matchMedia === 'function'
        && window.matchMedia('(prefers-reduced-motion: reduce)').matches
      if (lessMotion) return
      const fab = fabRef.current
      const fabRect = fab && fab.getClientRects().length > 0 ? fab.getBoundingClientRect() : null
      const origin = (event as CustomEvent<LaunchOrigin | null>).detail
      launches.current += 1
      setLaunch({
        id: launches.current,
        x: fabRect ? fabRect.left + fabRect.width / 2 : origin?.x ?? window.innerWidth / 2,
        y: fabRect ? fabRect.top + fabRect.height / 2 : origin?.y ?? window.innerHeight * 0.75,
        fromFab: fabRect !== null,
      })
    }
    window.addEventListener(LAUNCH_EVENT, onLaunch)
    return () => window.removeEventListener(LAUNCH_EVENT, onLaunch)
  }, [])

  useEffect(() => {
    if (!launch) return
    const timer = window.setTimeout(() => setLaunch(null), LAUNCH_MS)
    return () => window.clearTimeout(timer)
  }, [launch])

  // O número de avisos não lidos, a cada troca de tela ou de espaço; falha não aparece (o sino só fica sem número).
  useEffect(() => {
    if (!activeTenant) return
    let cancelled = false
    api.request<{ count: number }>('/notifications/unread-count', { tenant: true })
      .then((result) => { if (!cancelled) setUnread(result.count) })
      .catch(() => undefined)
    return () => {
      cancelled = true
    }
  }, [api, activeTenant, pathname])

  async function handleLogout() {
    setLoggingOut(true)
    setLogoutError(null)
    try {
      await logout()
      navigate('/entrar', { replace: true })
    } catch {
      setLogoutError('Não foi possível sair. Verifique sua conexão e tente de novo.')
    } finally {
      setLoggingOut(false)
    }
  }

  const links = ITEMS.map((item) => {
    const Icon = item.icon
    const active = isActive(item, pathname)
    return (
      <Link key={item.to} to={item.to} aria-current={active ? 'page' : undefined}
        className={[styles.link, active ? styles.active : '', item.desktopOnly ? styles.desktopOnly : '']
          .filter(Boolean).join(' ')}>
        <Icon className={styles.linkIcon} size={20} aria-hidden="true" />
        <span className={styles.long}>{item.label}</span>
        <span className={styles.short} aria-hidden="true">{item.short}</span>
        {item.unread && unread > 0 && (
          <>
            <span className={styles.badge} aria-hidden="true">{unread > 99 ? '99+' : unread}</span>
            <span className="visually-hidden">{unreadLabel(unread)}</span>
          </>
        )}
      </Link>
    )
  })

  return (
    <div className={styles.shell}>
      <aside className={styles.sidebar}>
        <div className={styles.brand}>
          <span className={styles.mark} aria-hidden="true">G</span>
          <span className={styles.brandName}>Gestor Pessoal</span>
        </div>
        <div className={styles.profile}>
          <span className={styles.avatar} aria-hidden="true">{initialsOf(user?.name ?? '')}</span>
          <span className={styles.userName}>{user?.name}</span>
        </div>
        {tenants.length > 1 ? (
          <select
            className={styles.tenantSelect}
            aria-label="Espaço financeiro"
            value={activeTenant?.tenantId ?? ''}
            onChange={(e) => selectTenant(e.target.value)}
          >
            {tenants.map((tenant) => (
              <option key={tenant.tenantId} value={tenant.tenantId}>{tenant.name}</option>
            ))}
          </select>
        ) : (
          <p className={styles.tenantName}>{activeTenant?.name}</p>
        )}
        <Link to="/notificacoes" className={styles.bell} aria-label={`Notificações${unreadLabel(unread)}`}
          aria-current={pathname.startsWith('/notificacoes') ? 'page' : undefined}>
          <Bell size={20} aria-hidden="true" />
          {unread > 0 && <span className={styles.bellBadge} aria-hidden="true">{unread > 99 ? '99+' : unread}</span>}
        </Link>
        <MoreMenu onLogout={handleLogout} logoutDisabled={!online || loggingOut} />
        <nav className={styles.nav} aria-label="Principal">
          {links.slice(0, 2)}
          <Link ref={fabRef} to="/movimentacoes/nova?tipo=EXPENSE" aria-label="Lançar movimentação"
            className={launch?.fromFab ? `${styles.fab} ${styles.fabReload}` : styles.fab}>
            <Plus size={26} aria-hidden="true" />
          </Link>
          {links.slice(2)}
        </nav>
        <div className={styles.sidebarFooter}>
          <ThemeSwitch />
          <InstallApp className={styles.logout} />
          <button className={styles.logout} type="button" onClick={handleLogout} disabled={!online || loggingOut}>
            <LogOut size={18} aria-hidden="true" />
            Sair
          </button>
        </div>
      </aside>
      <div className={styles.content}>
        <UpdateBanner />
        <OfflineBanner />
        {logoutError && <p className={styles.logoutError} role="alert">{logoutError}</p>}
        <main className={styles.main}>
          <Outlet />
        </main>
      </div>
      {launch && (
        <span key={launch.id} className={styles.launch} style={{ left: launch.x, top: launch.y }}
          data-testid="lancamento" aria-hidden="true">
          <span className={styles.launchBall}>
            <Plus size={26} />
          </span>
        </span>
      )}
    </div>
  )
}

/**
 * "Mais", só no celular (decisão 92): Categorias, Tema, Instalar app (decisão 110) e Sair. Esc e toque fora fecham; o foco vai para o primeiro
 * item ao abrir e volta para o botão ao fechar.
 */
function MoreMenu({ onLogout, logoutDisabled }: { onLogout: () => void; logoutDisabled: boolean }) {
  const [open, setOpen] = useState(false)
  const buttonRef = useRef<HTMLButtonElement>(null)
  const panelRef = useRef<HTMLDivElement>(null)
  const firstRef = useRef<HTMLAnchorElement>(null)
  const panelId = useId()
  const { pathname } = useLocation()

  function close() {
    setOpen(false)
    buttonRef.current?.focus()
  }

  useEffect(() => {
    if (!open) return
    firstRef.current?.focus()
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') close()
    }
    const onPointer = (event: PointerEvent) => {
      const target = event.target as Node
      if (!panelRef.current?.contains(target) && !buttonRef.current?.contains(target)) setOpen(false)
    }
    document.addEventListener('keydown', onKey)
    document.addEventListener('pointerdown', onPointer)
    return () => {
      document.removeEventListener('keydown', onKey)
      document.removeEventListener('pointerdown', onPointer)
    }
  }, [open])

  // Ao navegar, o menu fecha.
  useEffect(() => {
    setOpen(false)
  }, [pathname])

  return (
    <div className={styles.more}>
      <button ref={buttonRef} type="button" className={styles.moreButton} aria-expanded={open}
        aria-controls={panelId} onClick={() => (open ? close() : setOpen(true))}>
        <Menu size={20} aria-hidden="true" />
        <span>Mais</span>
      </button>
      {open && (
        <div ref={panelRef} id={panelId} role="dialog" aria-label="Mais" className={styles.morePanel}>
          <Link ref={firstRef} to="/categorias" className={styles.moreLink}>
            <Tags size={20} aria-hidden="true" />
            Categorias
          </Link>
          <Link to="/resumo" className={styles.moreLink}>
            <ChartPie size={20} aria-hidden="true" />
            Resumo
          </Link>
          <Link to="/compartilhar" className={styles.moreLink}>
            <Users size={20} aria-hidden="true" />
            Compartilhar
          </Link>
          <Link to="/plano" className={styles.moreLink}>
            <Gem size={20} aria-hidden="true" />
            Plano
          </Link>
          <ThemeSwitch />
          <InstallApp className={styles.logout} />
          <button type="button" className={styles.logout} onClick={onLogout} disabled={logoutDisabled}>Sair</button>
        </div>
      )}
    </div>
  )
}
