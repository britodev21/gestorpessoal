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
      {state.status === 'loading' && <p className={ui.loading} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert {...state.error} />}
      {state.status === 'ready' && <ColumnsForm batch={state.data} importApi={importApi} />}
    </div>
  )
}

const numberOf = (value: string) => (value === '' ? null : Number(value))
const textOf = (value: number | null) => (value === null ? '' : String(value))

/**
 * O sinal de um valor como o servidor lê (§10.9): menos na frente ou atrás e parênteses são negativo. Zero, vazio ou
 * texto dão 0. Serve só para a prévia dizer como cada linha vai entrar.
 */
function signOf(text: string | undefined): -1 | 0 | 1 {
  let value = (text ?? '').replace(/[\s\u00a0]/g, '')
  let negative = false
  if (value.startsWith('(') && value.endsWith(')')) {
    negative = true
    value = value.slice(1, -1)
  }
  value = value.replace('R$', '')
  if (value.startsWith('-') || value.startsWith('+')) {
    negative ||= value.startsWith('-')
    value = value.slice(1)
  } else if (value.endsWith('-')) {
    negative = true
    value = value.slice(0, -1)
  }
  if (!/^[\d.,]+$/.test(value) || !/[1-9]/.test(value)) return 0
  return negative ? -1 : 1
}

interface AmountChoice {
  split: boolean
  amount: number | null
  debit: number | null
  credit: number | null
  positiveIsOut: boolean
}

/** Como a linha vai entrar com as colunas escolhidas: "Despesa", "Receita" ou "—" quando não há valor. */
function kindOf(line: string[], choice: AmountChoice): string {
  const at = (column: number | null) => (column === null ? '' : line[column])
  if (choice.split) {
    if (signOf(at(choice.debit)) !== 0) return 'Despesa'
    return signOf(at(choice.credit)) !== 0 ? 'Receita' : '—'
  }
  const sign = signOf(at(choice.amount))
  if (sign === 0) return '—'
  return (choice.positiveIsOut ? -sign : sign) < 0 ? 'Despesa' : 'Receita'
}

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
  // Fatura de cartão traz o gasto positivo; extrato da conta, negativo (decisão 164). Vem sugerido pelo servidor.
  const [positiveIsOut, setPositiveIsOut] = useState(suggested.positiveIsOut ?? false)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)

  const columns = Array.from({ length: batch.columnCount }, (_, index) => {
    const name = hasHeader ? batch.sample[0]?.[index]?.trim() : ''
    return name || `Coluna ${index + 1}`
  })
  const lines = hasHeader ? batch.sample.slice(1) : batch.sample
  const choice: AmountChoice = {
    split, amount: numberOf(amount), debit: numberOf(debit), credit: numberOf(credit), positiveIsOut,
  }
  const rule = split
    ? 'Valor na coluna de débito vira saída; na de crédito, entrada.'
    : positiveIsOut
      ? 'Valor positivo vira saída; negativo, entrada (estorno, pagamento recebido).'
      : 'Valor negativo vira saída; positivo, entrada.'
  // O resumo da prévia muda na hora com as escolhas: no celular a tabela rola, e ele fica junto da escolha.
  const kinds = lines.map((line) => kindOf(line, choice))
  const outs = kinds.filter((kind) => kind === 'Despesa').length
  const ins = kinds.filter((kind) => kind === 'Receita').length
  const summary = `Na prévia: ${outs} ${outs === 1 ? 'despesa' : 'despesas'} e ${ins} ${ins === 1 ? 'receita' : 'receitas'}.`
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
      positiveIsOut: !split && positiveIsOut,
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
              <tr>
                {/* Primeiro: no celular a tabela rola para o lado e o resultado fica à vista. */}
                <th scope="col" className={styles.kindHead}>Entra como</th>
                {columns.map((name, index) => <th key={index} scope="col">{name}</th>)}
              </tr>
            </thead>
            <tbody>
              {lines.map((line, row) => (
                <tr key={row}>
                  <td className={kinds[row] === 'Despesa' ? styles.kindOut
                    : kinds[row] === 'Receita' ? styles.kindIn : styles.kind}>
                    {kinds[row]}
                  </td>
                  {columns.map((_, index) => <td key={index}>{line[index] ?? ''}</td>)}
                </tr>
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
        {formError && <FormAlert {...formError} />}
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
          <>
            <SelectField label="Valor" value={amount} onChange={(e) => setAmount(e.target.value)}
              error={fieldErrors.amountColumn}>
              {options}
            </SelectField>
            <fieldset className={styles.amountMode}>
              <legend>Como o arquivo mostra os gastos</legend>
              <label className={ui.checkbox}>
                <input type="radio" name="sinal" checked={!positiveIsOut} onChange={() => setPositiveIsOut(false)} />
                Gasto com sinal de menos (−), como no extrato da conta
              </label>
              <label className={ui.checkbox}>
                <input type="radio" name="sinal" checked={positiveIsOut} onChange={() => setPositiveIsOut(true)} />
                Gasto positivo, como na fatura do cartão
              </label>
            </fieldset>
          </>
        )}
        <p className={ui.muted}>{rule} {summary}</p>
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} aria-busy={saving || undefined} disabled={saving || !online}>
            {saving ? 'Lendo as linhas…' : 'Continuar'}
          </button>
        </div>
      </section>
    </form>
  )
}
