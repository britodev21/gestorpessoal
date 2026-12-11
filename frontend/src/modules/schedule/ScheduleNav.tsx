import { NavLink } from 'react-router'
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
  // No celular as partes quebram em duas linhas, sem nenhuma ficar para fora da tela (§10.23).
  return (
    <nav className={styles.sections} aria-label="Seções de A pagar e receber">
      {SECTIONS.map((section) => (
        <NavLink key={section.to} to={section.to} end={section.end}
          className={({ isActive }) => (isActive ? `${styles.sectionLink} ${styles.sectionActive}` : styles.sectionLink)}>
          {section.label}
        </NavLink>
      ))}
    </nav>
  )
}
