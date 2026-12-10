import { useCallback, useMemo, useState } from 'react'
import { Link, useParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { ConfirmAction } from '../../components/ConfirmAction'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createAccountApi } from '../../services/accountApi'
import { createCategoryApi } from '../../services/categoryApi'
import { createImportApi, type ImportApi } from '../../services/importApi'
import { createScheduleApi } from '../../services/scheduleApi'
import { ApiError, type ImportBatch, type ImportRow, type ImportRowInput } from '../../services/types'
import { ImportRowCard, type RowChoices } from './ImportRowCard'
import { FILTERS, rowNumberOf, similarRows, type RowFilter } from './importRows'
import { ImportSteps } from './ImportSteps'
import styles from './Imports.module.css'

/** Passo 3 (docs/architecture.md §10.9): revisar as linhas e confirmar (RN-56, RN-57); depois, o recibo. */
export function ImportReviewPage() {
  const { id = '' } = useParams()
  const { api } = useAuth()
  const importApi = useMemo(() => createImportApi(api), [api])
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const scheduleApi = useMemo(() => createScheduleApi(api), [api])
  const load = useCallback(() => Promise.all([
    importApi.getImport(id),
    accountApi.listAccounts(),
    categoryApi.listCategories(),
    scheduleApi.listEntries({ direction: 'OUT', situation: 'OPEN', size: 100 }),
    scheduleApi.listEntries({ direction: 'IN', situation: 'OPEN', size: 100 }),
  ]), [importApi, accountApi, categoryApi, scheduleApi, id])
  const { state } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Revise as linhas</h1>
        <Link to="/movimentacoes/importacoes">Importações anteriores</Link>
      </header>
      <ImportSteps current={3} />
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <Review initial={state.data[0]} importApi={importApi} choices={{
          categories: state.data[2],
          accounts: state.data[1].filter((account) => account.active && account.type !== 'CREDIT_CARD'
            && account.id !== state.data[0].accountId),
          entries: [...state.data[3].items, ...state.data[4].items],
        }} />
      )}
    </div>
  )
}

function Review({ initial, importApi, choices }: { initial: ImportBatch; importApi: ImportApi; choices: RowChoices }) {
  const online = useOnlineStatus()
  const [batch, setBatch] = useState(initial)
  const [filter, setFilter] = useState<RowFilter>('ALL')
  const [busyRow, setBusyRow] = useState<string | null>(null)
  const [rowErrors, setRowErrors] = useState<Record<string, string[]>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [confirming, setConfirming] = useState(false)

  if (batch.status === 'PROCESSING') {
    return (
      <section className={`${ui.card} ${ui.empty}`}>
        <p className={ui.muted}>As colunas deste extrato ainda não foram escolhidas.</p>
        <Link to={`/movimentacoes/importar/${batch.id}/colunas`} className={ui.primary}>Escolher as colunas</Link>
      </section>
    )
  }
  if (batch.status === 'CANCELED' || batch.status === 'FAILED') {
    return (
      <section className={`${ui.card} ${ui.empty}`}>
        <p className={ui.muted}>Esta importação foi cancelada. Nada entrou nas movimentações.</p>
        <Link to="/movimentacoes/importar" className={ui.primary}>Importar extrato</Link>
      </section>
    )
  }

  const confirmed = batch.status === 'CONFIRMED'
  const counts = new Map<RowFilter, number>([['ALL', batch.rows.length]])
  batch.rows.forEach((row) => counts.set(row.status, (counts.get(row.status) ?? 0) + 1))
  const toImport = counts.get('VALID') ?? 0
  const shown = filter === 'ALL' ? batch.rows : batch.rows.filter((row) => row.status === filter)

  async function update(row: ImportRow, input: ImportRowInput) {
    setBusyRow(row.id)
    setFormError(null)
    try {
      setBatch(await importApi.updateRow(batch.id, row.id, input))
      setRowErrors((current) => ({ ...current, [row.id]: [] }))
    } catch (error) {
      const fields = Object.values(fieldErrorsOf(error))
      setRowErrors((current) => ({ ...current, [row.id]: fields }))
      if (fields.length === 0) setFormError(toFormError(error))
    } finally {
      setBusyRow(null)
    }
  }

  async function confirm() {
    setConfirming(true)
    setFormError(null)
    try {
      setBatch(await importApi.confirm(batch.id))
      setRowErrors({})
    } catch (error) {
      const byRow: Record<string, string[]> = {}
      if (error instanceof ApiError && error.errors) {
        Object.entries(error.errors).forEach(([key, message]) => {
          const row = batch.rows.find((candidate) => candidate.rowNumber === rowNumberOf(key))
          if (row) byRow[row.id] = [message]
        })
      }
      setRowErrors(byRow)
      setFormError(Object.keys(byRow).length > 0
        ? { title: 'Algumas linhas precisam de ajuste', detail: 'Veja as mensagens nas linhas marcadas e tente de novo.' }
        : toFormError(error))
    } finally {
      setConfirming(false)
    }
  }

  async function cancel() {
    setBatch(await importApi.cancel(batch.id))
  }

  return (
    <>
      <p className={ui.muted}>{batch.fileName} · {batch.accountName}</p>
      {confirmed && (
        <section className={`${ui.card} ${styles.receipt}`}>
          <h2 className={styles.receiptTitle}>Importação concluída</h2>
          <p>
            {batch.importedRows} {batch.importedRows === 1 ? 'movimentação importada' : 'movimentações importadas'} de{' '}
            {batch.fileName}.
          </p>
          <div className={ui.actions}>
            <Link to="/movimentacoes" className={ui.primary}>Ver movimentações</Link>
          </div>
        </section>
      )}
      <div role="radiogroup" aria-label="Mostrar" className={styles.filters}>
        {FILTERS.filter((option) => option.value === 'ALL' || (counts.get(option.value) ?? 0) > 0).map((option) => (
          <label key={option.value} className={styles.filter}>
            <input type="radio" name="filtro-linhas" checked={filter === option.value}
              onChange={() => setFilter(option.value)} />
            <span>{option.label}</span>
            <span className={styles.filterCount}>{counts.get(option.value) ?? 0}</span>
          </label>
        ))}
      </div>
      {formError && <FormAlert title={formError.title} detail={formError.detail} />}
      <ul className={styles.rows} aria-label="Linhas do extrato">
        {shown.map((row) => (
          <ImportRowCard key={row.id} row={row} choices={choices} busy={busyRow === row.id || !online}
            editable={!confirmed && (row.status === 'VALID' || row.status === 'IGNORED')}
            similar={similarRows(row, batch.rows).length} errors={rowErrors[row.id] ?? []}
            onChange={(input) => update(row, input)} />
        ))}
      </ul>
      {!confirmed && (
        <div className={styles.confirmBar}>
          <button type="button" className={ui.primary} onClick={confirm}
            disabled={toImport === 0 || confirming || busyRow !== null || !online}>
            {confirming ? 'Importando…' : `Importar ${toImport} ${toImport === 1 ? 'movimentação' : 'movimentações'}`}
          </button>
          <ConfirmAction label="Cancelar importação" confirmLabel="Cancelar importação"
            message="As linhas lidas são descartadas e nada entra nas movimentações." onConfirm={cancel}
            disabled={!online} />
        </div>
      )}
    </>
  )
}
