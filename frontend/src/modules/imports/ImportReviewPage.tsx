import { useCallback, useMemo } from 'react'
import { useParams } from 'react-router'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData } from '../../hooks/useTenantData'
import { createImportApi } from '../../services/importApi'
import { ImportSteps } from './ImportSteps'

/** Passo 3 (docs/architecture.md §10.9): revisar as linhas e confirmar. */
export function ImportReviewPage() {
  const { id = '' } = useParams()
  const { api } = useAuth()
  const importApi = useMemo(() => createImportApi(api), [api])
  const load = useCallback(() => importApi.getImport(id), [importApi, id])
  const { state } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Revise as linhas</h1>
      </header>
      <ImportSteps current={3} />
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
    </div>
  )
}
