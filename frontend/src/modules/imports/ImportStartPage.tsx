import { useCallback, useMemo, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import formStyles from '../../components/FormField.module.css'
import { SelectField } from '../../components/SelectField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createAccountApi } from '../../services/accountApi'
import { createImportApi } from '../../services/importApi'
import { ImportSteps } from './ImportSteps'
import styles from './Imports.module.css'

/** Passo 1 (docs/architecture.md §10.9): a conta do extrato e o arquivo, CSV ou XLSX até 5 MB (RN-51). */
export function ImportStartPage() {
  const { api } = useAuth()
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const importApi = useMemo(() => createImportApi(api), [api])
  const load = useCallback(() => accountApi.listAccounts(), [accountApi])
  const { state } = useTenantData(load)
  const [accountId, setAccountId] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [sending, setSending] = useState(false)
  // Extrato só de conta que não é cartão e está ativa (RN-51, decisão 27).
  const accounts = state.status === 'ready'
    ? state.data.filter((account) => account.active && account.type !== 'CREDIT_CARD')
      .sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'))
    : []

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const errors: Record<string, string> = {}
    if (!accountId) errors.accountId = 'Escolha a conta do extrato.'
    if (!file) errors.file = 'Escolha o arquivo do extrato.'
    setFieldErrors(errors)
    setFormError(null)
    if (!file || Object.keys(errors).length > 0) return
    setSending(true)
    try {
      const batch = await importApi.upload(accountId, file)
      navigate(`/movimentacoes/importar/${batch.id}/colunas`)
    } catch (error) {
      const fields = fieldErrorsOf(error)
      setFieldErrors(fields)
      if (Object.keys(fields).length === 0) setFormError(toFormError(error))
    } finally {
      setSending(false)
    }
  }

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Importar extrato</h1>
        <Link to="/movimentacoes">Voltar para movimentações</Link>
      </header>
      <ImportSteps current={1} />
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <form className={`${ui.card} ${ui.form}`} onSubmit={handleSubmit} noValidate>
          {formError && <FormAlert title={formError.title} detail={formError.detail} />}
          <SelectField label="Conta do extrato" value={accountId} onChange={(e) => setAccountId(e.target.value)}
            error={fieldErrors.accountId}>
            <option value="">Escolha a conta</option>
            {accounts.map((account) => <option key={account.id} value={account.id}>{account.name}</option>)}
          </SelectField>
          <div className={formStyles.field}>
            <label className={formStyles.label} htmlFor="arquivo-extrato">Arquivo do extrato</label>
            <input id="arquivo-extrato" type="file" accept=".csv,.txt,.xlsx" className={styles.file}
              aria-invalid={fieldErrors.file ? true : undefined}
              aria-describedby={fieldErrors.file ? 'arquivo-extrato-erro' : 'arquivo-extrato-dica'}
              onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            {fieldErrors.file
              ? <p id="arquivo-extrato-erro" className={formStyles.error}>{fieldErrors.file}</p>
              : <p id="arquivo-extrato-dica" className={ui.muted}>CSV ou XLSX, até 5 MB. Exporte o extrato no app ou no site do banco.</p>}
          </div>
          <div className={ui.actions}>
            <button type="submit" className={ui.primary} disabled={sending || !online}>
              {sending ? 'Enviando…' : 'Enviar'}
            </button>
          </div>
        </form>
      )}
      <Link to="/movimentacoes/importacoes" className={styles.previous}>Importações anteriores</Link>
    </div>
  )
}
