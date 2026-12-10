import { Pencil } from 'lucide-react'
import { useId, useState, type FormEvent, type ReactNode } from 'react'
import { Link } from 'react-router'
import type { Account, Category, ImportRow, ImportRowInput, ImportRowType, ScheduledEntry } from '../../services/types'
import { formatDate } from '../../services/dates'
import { formatMoney } from '../../services/money'
import { missingOf } from './importRows'
import styles from './Imports.module.css'

const TYPE_LABELS: Record<ImportRowType, string> = {
  INCOME: 'Receita', EXPENSE: 'Despesa', TRANSFER: 'Transferência', SETTLEMENT: 'Quitação',
}

export interface RowChoices {
  categories: Category[]
  /** Contas que podem ser a outra ponta da transferência: ativas, sem cartões e sem a do extrato. */
  accounts: Account[]
  entries: ScheduledEntry[]
}

interface Props {
  row: ImportRow
  choices: RowChoices
  editable: boolean
  busy: boolean
  similar: number
  errors: string[]
  onChange: (input: ImportRowInput) => void
}

/** Uma linha do extrato na revisão: data, descrição, valor, o tipo e o que ele pede, e os avisos (RN-56). */
export function ImportRowCard({ row, choices, editable, busy, similar, errors, onChange }: Props) {
  const out = row.direction === 'OUT'
  const types: ImportRowType[] = out ? ['EXPENSE', 'TRANSFER', 'SETTLEMENT'] : ['INCOME', 'TRANSFER', 'SETTLEMENT']
  const classify = (input: Partial<ImportRowInput>): ImportRowInput => ({
    rowType: row.rowType ?? undefined, categoryId: null, counterpartAccountId: null, scheduledEntryId: null, ...input,
  })
  const categories = choices.categories.filter((category) => category.active
    && category.type === (out ? 'EXPENSE' : 'INCOME'))
  const entries = choices.entries.filter((entry) => entry.direction === row.direction)
  const missing = missingOf(row)
  const amount = row.amount && row.direction ? `${out ? '−' : '+'}${formatMoney(row.amount)}` : ''
  // A API só aceita trocar a descrição das linhas que ainda podem ser importadas.
  const renamable = editable && (row.status === 'VALID' || row.status === 'IGNORED')
  const [draft, setDraft] = useState<string | null>(null)
  const inputId = useId()

  function saveName(event: FormEvent) {
    event.preventDefault()
    const name = draft?.trim() ?? ''
    setDraft(null)
    if (name && name !== row.description) onChange({ description: name })
  }

  return (
    <li className={`${styles.row} ${row.status === 'VALID' ? '' : styles.rowMuted}`}>
      <div className={styles.rowTop}>
        <span className={styles.rowDate}>{row.date ? formatDate(row.date).slice(0, 5) : `Linha ${row.rowNumber}`}</span>
        <span className={styles.rowName}>
          <span className={styles.rowDescription}>{row.description ?? '—'}</span>
          {renamable && draft === null && (
            <button type="button" className={styles.rename} aria-label="Editar descrição" disabled={busy}
              onClick={() => setDraft(row.description ?? '')}>
              <Pencil size={16} aria-hidden="true" />
            </button>
          )}
        </span>
        <span className={`${styles.rowAmount} ${out ? '' : styles.rowIn}`}>{amount}</span>
      </div>
      {draft !== null && (
        <form className={styles.renameForm} onSubmit={saveName}>
          <label className={styles.choiceLabel} htmlFor={inputId}>Descrição</label>
          <input id={inputId} className={styles.renameInput} value={draft} maxLength={255} autoFocus
            onChange={(e) => setDraft(e.target.value)} onKeyDown={(e) => { if (e.key === 'Escape') setDraft(null) }} />
          <div className={styles.renameActions}>
            <button type="submit" className={styles.renameSave}>Salvar</button>
            <button type="button" className={styles.renameCancel} onClick={() => setDraft(null)}>Cancelar</button>
          </div>
        </form>
      )}
      <div className={styles.badges}>
        {row.possibleDuplicate && <span className={`${styles.badge} ${styles.badgeWarn}`}>Possível duplicata</span>}
        {row.status === 'DUPLICATE' && <span className={styles.badge}>Já importada</span>}
        {row.status === 'IGNORED' && !row.possibleDuplicate && <span className={styles.badge}>Ignorada</span>}
        {row.status === 'IMPORTED' && row.transactionId && (
          <Link to={`/movimentacoes/${row.transactionId}`} className={`${styles.badge} ${styles.badgeDone}`}>Importada</Link>
        )}
      </div>
      {row.status === 'INVALID' && <p className={styles.rowRaw}>Lido: {row.raw.join(' · ')}</p>}
      {row.errors.map((message) => <p key={message} className={styles.rowError}>{message}</p>)}

      {editable && (
        <div className={styles.controls}>
          <Choice label="Tipo" value={row.rowType ?? ''} disabled={busy}
            onChange={(value) => onChange(classify({ rowType: value as ImportRowType }))}>
            {types.map((type) => <option key={type} value={type}>{TYPE_LABELS[type]}</option>)}
          </Choice>
          {(row.rowType === 'INCOME' || row.rowType === 'EXPENSE') && (
            <Choice label="Categoria" value={row.categoryId ?? ''} disabled={busy}
              onChange={(value) => onChange(classify({ categoryId: value || null }))}>
              <option value="">Escolha a categoria</option>
              {categories.map((category) => <option key={category.id} value={category.id}>{category.name}</option>)}
            </Choice>
          )}
          {row.rowType === 'TRANSFER' && (
            <Choice label="Outra conta" value={row.counterpartAccountId ?? ''} disabled={busy}
              onChange={(value) => onChange(classify({ counterpartAccountId: value || null }))}>
              <option value="">Escolha a conta</option>
              {choices.accounts.map((account) => <option key={account.id} value={account.id}>{account.name}</option>)}
            </Choice>
          )}
          {row.rowType === 'SETTLEMENT' && (
            <Choice label="Lançamento previsto" value={row.scheduledEntryId ?? ''} disabled={busy}
              onChange={(value) => onChange(classify({ scheduledEntryId: value || null }))}>
              <option value="">Escolha o lançamento</option>
              {row.scheduledEntryId && !entries.some((entry) => entry.id === row.scheduledEntryId) && (
                <option value={row.scheduledEntryId}>Lançamento sugerido</option>
              )}
              {entries.map((entry) => (
                <option key={entry.id} value={entry.id}>
                  {entry.description} · vence {formatDate(entry.dueDate).slice(0, 5)} · {formatMoney(entry.remainingAmount)}
                </option>
              ))}
            </Choice>
          )}
          <label className={styles.ignore}>
            <input type="checkbox" checked={row.status === 'IGNORED'} disabled={busy}
              onChange={(e) => onChange({ ignored: e.target.checked })} />
            Ignorar
          </label>
        </div>
      )}
      {editable && missing && <p className={styles.rowHint}>{missing}</p>}
      {editable && similar > 0 && row.status === 'VALID' && !missing && row.rowType !== 'SETTLEMENT' && (
        <button type="button" className={styles.similar} disabled={busy}
          onClick={() => onChange({ ...classify({ categoryId: row.categoryId, counterpartAccountId: row.counterpartAccountId }),
            applyToSimilar: true })}>
          Usar em mais {similar} {similar === 1 ? 'linha igual' : 'linhas iguais'}
        </button>
      )}
      {errors.map((message) => <p key={message} className={styles.rowError}>{message}</p>)}
    </li>
  )
}

function Choice({ label, value, disabled, onChange, children }: {
  label: string
  value: string
  disabled: boolean
  onChange: (value: string) => void
  children: ReactNode
}) {
  const id = useId()
  return (
    <div className={styles.choice}>
      <label className={styles.choiceLabel} htmlFor={id}>{label}</label>
      <select id={id} value={value} disabled={disabled} onChange={(e) => onChange(e.target.value)}>{children}</select>
    </div>
  )
}
