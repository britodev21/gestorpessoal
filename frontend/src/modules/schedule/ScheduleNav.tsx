import { useEffect, useRef } from 'react'
import { NavLink, useLocation } from 'react-router'
import styles from './Schedule.module.css'

const SECTIONS = [
  { to: '/previstos', label: 'Lançamentos', end: true },
  { to: '/previstos/recorrencias', label: 'Recorrências', end: false },
  { to: '/previstos/parcelamentos', label: 'Parcelamentos', end: false },
  { to: '/previstos/emprestimos', label: 'Empréstimos', end: false },
  { to: '/previstos/agenda', label: 'Agenda', end: false },
] as const

/** As partes de "A pagar e receber" (§12 itens 64 e 83); a atual tem aria-current="page". */
export function ScheduleNav() {
  const { pathname } = useLocation()
  const navRef = useRef<HTMLElement>(null)
  // No celular as abas rolam para o lado: a atual fica à vista, como no menu principal.
  useEffect(() => {
    const current = navRef.current?.querySelector<HTMLElement>('[aria-current="page"]')
    current?.scrollIntoView?.({ block: 'nearest', inline: 'nearest' })
  }, [pathname])
  return (
    <nav ref={navRef} className={styles.sections} aria-label="Seções de A pagar e receber">
      {SECTIONS.map((section) => (
        <NavLink key={section.to} to={section.to} end={section.end}
          className={({ isActive }) => (isActive ? `${styles.sectionLink} ${styles.sectionActive}` : styles.sectionLink)}>
          {section.label}
        </NavLink>
      ))}
    </nav>
  )
}
