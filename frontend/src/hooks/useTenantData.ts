import { useCallback, useEffect, useState } from 'react'
import { toFormError, type FormError } from '../components/apiErrors'
import { useAuth } from '../contexts/useAuth'

export type DataState<T> =
  | { status: 'loading' }
  | { status: 'ready'; data: T }
  | { status: 'error'; error: FormError }

/**
 * Carrega dados do espaço financeiro ativo. Ao trocar de espaço, volta a "carregando" até chegar o
 * resultado do novo espaço; {@code reload} busca de novo mantendo os dados atuais na tela.
 * {@code load} precisa ser estável (useCallback/useMemo).
 */
export function useTenantData<T>(load: () => Promise<T>): { state: DataState<T>; reload: () => void } {
  const { activeTenant } = useAuth()
  const tenantId = activeTenant?.tenantId
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ tenantId: string; state: DataState<T> } | null>(null)
  const state: DataState<T> = loaded && loaded.tenantId === tenantId ? loaded.state : { status: 'loading' }

  useEffect(() => {
    if (!tenantId) return
    let cancelled = false
    load()
      .then((data) => {
        if (!cancelled) setLoaded({ tenantId, state: { status: 'ready', data } })
      })
      .catch((error: unknown) => {
        if (!cancelled) setLoaded({ tenantId, state: { status: 'error', error: toFormError(error) } })
      })
    return () => {
      cancelled = true
    }
  }, [load, tenantId, version])

  const reload = useCallback(() => setVersion((value) => value + 1), [])
  return { state, reload }
}
