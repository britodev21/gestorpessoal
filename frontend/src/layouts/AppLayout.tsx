import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { OfflineBanner } from '../components/OfflineBanner'
import { useAuth } from '../contexts/useAuth'
import { useOnlineStatus } from '../hooks/useOnlineStatus'
import styles from './AppLayout.module.css'

export function AppLayout() {
  const { user, tenants, activeTenant, selectTenant, logout } = useAuth()
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const [loggingOut, setLoggingOut] = useState(false)
  const [logoutError, setLogoutError] = useState<string | null>(null)
  const navRef = useRef<HTMLElement>(null)
  const { pathname } = useLocation()

  // No celular o menu é uma faixa que rola para o lado: o item da página atual fica à vista.
  useEffect(() => {
    const current = navRef.current?.querySelector<HTMLElement>('[aria-current="page"]')
    current?.scrollIntoView?.({ block: 'nearest', inline: 'nearest' })
  }, [pathname])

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

  return (
    <div className={styles.shell}>
      <aside className={styles.sidebar}>
        <div className={styles.brand}>
          <span className={styles.mark} aria-hidden="true">G</span>
          <span>Gestor Pessoal</span>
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
        <nav ref={navRef} className={styles.nav} aria-label="Principal">
          <NavLink to="/" end className={({ isActive }) => (isActive ? `${styles.link} ${styles.active}` : styles.link)}>
            Visão geral
          </NavLink>
          <NavLink to="/movimentacoes" className={({ isActive }) => (isActive ? `${styles.link} ${styles.active}` : styles.link)}>
            Movimentações
          </NavLink>
          <NavLink to="/previstos" className={({ isActive }) => (isActive ? `${styles.link} ${styles.active}` : styles.link)}>
            A pagar e receber
          </NavLink>
          {pathname.startsWith('/cartoes') ? (
            // Os cartões são contas (§12 item 72): "Contas" continua marcado nas páginas deles.
            <Link to="/contas" aria-current="page" className={`${styles.link} ${styles.active}`}>Contas</Link>
          ) : (
            <NavLink to="/contas" className={({ isActive }) => (isActive ? `${styles.link} ${styles.active}` : styles.link)}>
              Contas
            </NavLink>
          )}
          <NavLink to="/categorias" className={({ isActive }) => (isActive ? `${styles.link} ${styles.active}` : styles.link)}>
            Categorias
          </NavLink>
        </nav>
      </aside>
      <div className={styles.content}>
        <OfflineBanner />
        <header className={styles.topbar}>
          {logoutError && <span className={styles.logoutError} role="alert">{logoutError}</span>}
          <span className={styles.userName}>{user?.name}</span>
          <button className={styles.logout} type="button" onClick={handleLogout} disabled={!online || loggingOut}>
            Sair
          </button>
        </header>
        <main className={styles.main}>
          <Outlet />
        </main>
      </div>
    </div>
  )
}
