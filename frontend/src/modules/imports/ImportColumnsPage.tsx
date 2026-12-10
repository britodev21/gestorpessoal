import { useCallback, useMemo, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { SelectField } from '../../components/SelectField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createImportApi, type ImportApi } from '../../services/importApi'
import type { ColumnMapping, ImportBatch } from '../../services/types'
import { ImportSteps } from './ImportSteps'
import styles from './Imports.module.css'

/** Passo 2 (docs/architecture.md §10.9): as primeiras linhas e as colunas de data, descrição e valor. */
export function ImportColumnsPage() {
  const { id = '' } = useParams()
  const { api } = useAuth()
  const importApi = useMemo(() => createImportApi(api), [api])
  const load = useCallback(() => importApi.getImport(id), [importApi, id])
  const { state } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Escolha as colunas</h1>
        <Link to="/movimentacoes/importar">Enviar outro arquivo</Link>
      </header>
      <ImportSteps current={2} />
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && <ColumnsForm batch={state.data} importApi={importApi} />}
    </div>
  )
}

const numberOf = (value: string) => (value === '' ? null : Number(value))
const textOf = (value: number | null) => (value === null ? '' : String(value))

function ColumnsForm({ batch, importApi }: { batch: ImportBatch; importApi: ImportApi }) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const suggested = batch.mapping
  const [hasHeader, setHasHeader] = useState(suggested.hasHeader)
  const [split, setSplit] = useState(suggested.amountColumn === null
    && (suggested.debitColumn !== null || suggested.creditColumn !== null))
  const [date, setDate] = useState(textOf(suggested.dateColumn))
  const [description, setDescription] = useState(textOf(suggested.descriptionColumn))
  const [amount, setAmount] = useState(textOf(suggested.amountColumn))
  const [debit, setDebit] = useState(textOf(suggested.debitColumn))
  const [credit, setCredit] = useState(textOf(suggested.creditColumn))
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)

  const columns = Array.from({ length: batch.columnCount }, (_, index) => {
    const name = hasHeader ? batch.sample[0]?.[index]?.trim() : ''
    return name || `Coluna ${index + 1}`
  })
  const lines = hasHeader ? batch.sample.slice(1) : batch.sample
  const options = (
    <>
      <option value="">Escolha a coluna</option>
      {columns.map((name, index) => <option key={index} value={index}>{name}</option>)}
    </>
  )

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const mapping: ColumnMapping = {
      hasHeader,
      dateColumn: numberOf(date),
      descriptionColumn: numberOf(description),
      amountColumn: split ? null : numberOf(amount),
      debitColumn: split ? numberOf(debit) : null,
      creditColumn: split ? numberOf(credit) : null,
    }
    setSaving(true)
    setFieldErrors({})
    setFormError(null)
    try {
      await importApi.map(batch.id, mapping)
      navigate(`/movimentacoes/importar/${batch.id}`)
    } catch (error) {
      const fields = fieldErrorsOf(error)
      setFieldErrors(fields)
      if (Object.keys(fields).length === 0) setFormError(toFormError(error))
    } finally {
      setSaving(false)
    }
  }

  return (
    <form className={ui.form} onSubmit={handleSubmit} noValidate>
      <section className={ui.card}>
        <p className={ui.muted}>{batch.fileName} · {batch.accountName}</p>
        <div className={styles.previewScroll}>
          <table className={styles.preview}>
            <caption className="visually-hidden">Primeiras linhas do arquivo</caption>
            <thead>
              <tr>{columns.map((name, index) => <th key={index} scope="col">{name}</th>)}</tr>
            </thead>
            <tbody>
              {lines.map((line, row) => (
                <tr key={row}>{columns.map((_, index) => <td key={index}>{line[index] ?? ''}</td>)}</tr>
              ))}
            </tbody>
          </table>
        </div>
        <label className={ui.checkbox}>
          <input type="checkbox" checked={hasHeader} onChange={(e) => setHasHeader(e.target.checked)} />
          A primeira linha é o cabeçalho
        </label>
      </section>

      <section className={`${ui.card} ${ui.form}`}>
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}
        <div className={styles.columnsGrid}>
          <SelectField label="Data" value={date} onChange={(e) => setDate(e.target.value)} error={fieldErrors.dateColumn}>
            {options}
          </SelectField>
          <SelectField label="Descrição" value={description} onChange={(e) => setDescription(e.target.value)}
            error={fieldErrors.descriptionColumn}>
            {options}
          </SelectField>
        </div>
        <fieldset className={styles.amountMode}>
          <legend>Como vem o valor</legend>
          <label className={ui.checkbox}>
            <input type="radio" name="modo-valor" checked={!split} onChange={() => setSplit(false)} />
            Uma coluna com sinal
          </label>
          <label className={ui.checkbox}>
            <input type="radio" name="modo-valor" checked={split} onChange={() => setSplit(true)} />
            Débito e crédito em colunas separadas
          </label>
        </fieldset>
        {split ? (
          <div className={styles.columnsGrid}>
            <SelectField label="Débito" value={debit} onChange={(e) => setDebit(e.target.value)}
              error={fieldErrors.debitColumn ?? fieldErrors.amountColumn}>
              {options}
            </SelectField>
            <SelectField label="Crédito" value={credit} onChange={(e) => setCredit(e.target.value)}
              error={fieldErrors.creditColumn}>
              {options}
            </SelectField>
          </div>
        ) : (
          <SelectField label="Valor" value={amount} onChange={(e) => setAmount(e.target.value)}
            error={fieldErrors.amountColumn}>
            {options}
          </SelectField>
        )}
        <p className={ui.muted}>Valor negativo ou de débito vira saída; positivo ou de crédito, entrada.</p>
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={saving || !online}>
            {saving ? 'Lendo as linhas…' : 'Continuar'}
          </button>
        </div>
      </section>
    </form>
  )
}
