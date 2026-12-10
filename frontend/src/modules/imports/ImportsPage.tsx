import { useCallback, useMemo } from 'react'
import { Link } from 'react-router'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useTenantData } from '../../hooks/useTenantData'
import { formatInstantDate } from '../../services/dates'
import { createImportApi } from '../../services/importApi'
import type { ImportBatch } from '../../services/types'
import styles from './Imports.module.css'

/** Onde cada importação parou, e para onde o link leva. */
function situationOf(batch: ImportBatch): { text: string; to: string | null } {
  switch (batch.status) {
    case 'CONFIRMED':
      return { text: `Importada · ${batch.importedRows} movimentações`, to: `/movimentacoes/importar/${batch.id}` }
    case 'READY':
      return { text: `Em revisão · ${batch.validRows} para importar`, to: `/movimentacoes/importar/${batch.id}` }
    case 'PROCESSING':
      return { text: 'Falta escolher as colunas', to: `/movimentacoes/importar/${batch.id}/colunas` }
    case 'CANCELED':
      return { text: 'Cancelada', to: null }
    default:
      return { text: 'Não foi possível ler', to: null }
  }
}

/** /movimentacoes/importacoes: as importações, das mais novas às mais antigas (§10.9). */
export function ImportsPage() {
  const { api, activeTenant } = useAuth()
  const importApi = useMemo(() => createImportApi(api), [api])
  const load = useCallback(() => importApi.listImports(), [importApi])
  const { state } = useTenantData(load)

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Importações</h1>
        <Link to="/movimentacoes/importar" className={ui.primary}>Importar extrato</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && state.data.length === 0 && (
        <p className={`${ui.card} ${ui.muted}`}>Nenhuma importação ainda.</p>
      )}
      {state.status === 'ready' && state.data.length > 0 && (
        <ul className={`${ui.card} ${styles.batches}`} aria-label="Importações">
          {state.data.map((batch) => {
            const situation = situationOf(batch)
            return (
              <li key={batch.id} className={styles.batch}>
                {situation.to
                  ? <Link to={situation.to} className={styles.batchName}>{batch.fileName}</Link>
                  : <span className={styles.batchName}>{batch.fileName}</span>}
                <span className={ui.muted}>
                  {batch.accountName} · {formatInstantDate(batch.createdAt, activeTenant?.timezone)}
                </span>
                <span className={styles.batchSituation}>{situation.text}</span>
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )
}
