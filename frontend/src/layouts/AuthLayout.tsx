import type { ReactNode } from 'react'
import { OfflineBanner } from '../components/OfflineBanner'
import { UpdateBanner } from '../components/UpdateBanner'
import styles from './AuthLayout.module.css'

interface AuthLayoutProps {
  title: string
  subtitle?: string
  footer?: ReactNode
  children: ReactNode
}

export function AuthLayout({ title, subtitle, footer, children }: AuthLayoutProps) {
  return (
    <div className={styles.page}>
      <UpdateBanner />
      <OfflineBanner />
      <div className={styles.layout}>
        <aside className={styles.brand}>
          <div className={styles.logo}>
            <span className={styles.mark} aria-hidden="true">G</span>
            Gestor Pessoal
          </div>
          <p className={styles.tagline}>
            Saiba o que vai sair, o que vai entrar e quanto você tem de verdade.
          </p>
        </aside>
        <main className={styles.main}>
          <div className={styles.card}>
            <h1 className={styles.title}>{title}</h1>
            {subtitle && <p className={styles.subtitle}>{subtitle}</p>}
            {children}
            {footer && <div className={styles.footer}>{footer}</div>}
          </div>
        </main>
      </div>
    </div>
  )
}
