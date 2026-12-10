import { useRef, useState, type KeyboardEvent } from 'react'
import { formatDate } from '../../services/dates'
import { formatMoney, toCents } from '../../services/money'
import type { Summary } from '../../services/types'
import styles from './Summary.module.css'

const WEEKDAYS = ['dom', 'seg', 'ter', 'qua', 'qui', 'sex', 'sáb']
/** No mês, o eixo marca um dia por semana, para os números não se atropelarem no celular. */
const MONTH_TICKS = new Set([1, 8, 15, 22, 29])

function dayMonth(date: string): string {
  return formatDate(date).slice(0, 5)
}

function tick(date: string, weekly: boolean): string {
  if (weekly) return WEEKDAYS[new Date(`${date}T12:00:00Z`).getUTCDay()]
  const day = Number(date.slice(8))
  return MONTH_TICKS.has(day) ? String(day) : ''
}

/**
 * Gasto de cada dia em barras finas, na cor das despesas (dataviz, decisão 116). Sem toque, o rótulo mostra o dia de
 * maior gasto; tocar, passar o mouse ou andar com as setas do teclado mostra o dia escolhido. Cada barra é um botão
 * com o dia e o valor no nome, e só a escolhida entra no Tab, para o grupo ser uma parada só.
 */
export function DailyBars({ days, today, weekly }: { days: Summary['days']; today: string; weekly: boolean }) {
  const cents = days.map((day) => Number(toCents(day.expense)))
  const max = Math.max(0, ...cents)
  const biggest = cents.indexOf(max)
  const [picked, setPicked] = useState<number | null>(null)
  const shown = picked ?? biggest
  const buttons = useRef<(HTMLButtonElement | null)[]>([])

  function move(index: number) {
    const next = Math.max(0, Math.min(days.length - 1, index))
    setPicked(next)
    buttons.current[next]?.focus()
  }

  function onKeyDown(event: KeyboardEvent, index: number) {
    const target = { ArrowRight: index + 1, ArrowLeft: index - 1, Home: 0, End: days.length - 1 }[event.key]
    if (target === undefined) return
    event.preventDefault()
    move(target)
  }

  return (
    <div className={styles.daily}>
      <p className={styles.readout} role="status">
        {picked === null ? 'Maior gasto: ' : ''}
        {dayMonth(days[shown].date)} · <strong>{formatMoney(days[shown].expense)}</strong>
      </p>
      <div className={styles.bars} role="group" aria-label="Gasto de cada dia">
        {days.map((day, index) => {
          const height = max === 0 ? 0 : Math.max((cents[index] / max) * 100, cents[index] > 0 ? 3 : 0)
          return (
            <button key={day.date} ref={(element) => { buttons.current[index] = element }} type="button"
              className={styles.column} aria-label={`${dayMonth(day.date)}: ${formatMoney(day.expense)}`}
              aria-pressed={index === shown} tabIndex={index === shown ? 0 : -1}
              onClick={() => setPicked(index)}
              onPointerEnter={(event) => { if (event.pointerType === 'mouse') setPicked(index) }}
              onKeyDown={(event) => onKeyDown(event, index)}>
              <span className={styles.bar} style={{ height: `${height}%` }} />
            </button>
          )
        })}
      </div>
      <div className={styles.axis} aria-hidden="true">
        {days.map((day) => (
          <span key={day.date} className={day.date === today ? styles.today : undefined}>{tick(day.date, weekly)}</span>
        ))}
      </div>
    </div>
  )
}
