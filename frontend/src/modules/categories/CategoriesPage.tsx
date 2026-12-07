import { useCallback, useMemo, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createCategoryApi } from '../../services/categoryApi'
import type { CategoryType } from '../../services/types'
import { CategoryIcon } from './CategoryIcon'
import { categoryTypeFromQuery } from './categoryTypes'
import styles from './Categories.module.css'

const TABS: { type: CategoryType; label: string; listLabel: string }[] = [
  { type: 'EXPENSE', label: 'Despesas', listLabel: 'Categorias de despesa' },
  { type: 'INCOME', label: 'Receitas', listLabel: 'Categorias de receita' },
]

export function CategoriesPage() {
  const { api } = useAuth()
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const online = useOnlineStatus()
  const load = useCallback(() => categoryApi.listCategories(), [categoryApi])
  const { state, reload } = useTenantData(load)
  const [searchParams, setSearchParams] = useSearchParams()
  const [actionError, setActionError] = useState<FormError | null>(null)
  // A aba ativa fica na URL (?tipo=INCOME), para voltar a ela depois do formulário.
  const activeType = categoryTypeFromQuery(searchParams.get('tipo'))
  const tab = TABS.find((option) => option.type === activeType) ?? TABS[0]

  // Uma reativação por vez: o ref barra o segundo clique antes de o botão ser desabilitado na tela.
  const reactivating = useRef(false)
  const [pendingId, setPendingId] = useState<string | null>(null)

  async function reactivate(id: string) {
    if (reactivating.current) return
    reactivating.current = true
    setPendingId(id)
    setActionError(null)
    try {
      await categoryApi.reactivateCategory(id)
      reload()
    } catch (error) {
      setActionError(toFormError(error))
    } finally {
      reactivating.current = false
      setPendingId(null)
    }
  }

  const ofType = state.status === 'ready' ? state.data.filter((category) => category.type === activeType) : []
  const active = ofType.filter((category) => category.active)
  const archived = ofType.filter((category) => !category.active)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Categorias</h1>
        <Link to={`/categorias/nova?tipo=${activeType}`} className={ui.primary}>Nova categoria</Link>
      </header>

      <div className={styles.tabs} role="tablist" aria-label="Tipo de categoria">
        {TABS.map((option) => (
          <button
            key={option.type}
            type="button"
            role="tab"
            id={`aba-${option.type}`}
            aria-selected={option.type === activeType}
            aria-controls="painel-categorias"
            className={styles.tab}
            onClick={() => setSearchParams({ tipo: option.type }, { replace: true })}
          >
            {option.label}
          </button>
        ))}
      </div>

      {actionError && <FormAlert title={actionError.title} detail={actionError.detail} />}

      <section id="painel-categorias" role="tabpanel" aria-labelledby={`aba-${activeType}`} className={ui.card}>
        {state.status === 'loading' && <p className={ui.muted} role="status">Carregando categorias…</p>}
        {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
        {state.status === 'ready' && active.length === 0 && (
          <p className={ui.muted}>Nenhuma categoria ativa deste tipo.</p>
        )}
        {active.length > 0 && (
          <ul className={styles.list} aria-label={tab.listLabel}>
            {active.map((category) => (
              <li key={category.id}>
                <Link to={`/categorias/${category.id}`} className={styles.row}>
                  <span className={styles.bubble} style={{ background: category.color }}>
                    <CategoryIcon name={category.icon} />
                  </span>
                  {category.name}
                </Link>
              </li>
            ))}
          </ul>
        )}
      </section>

      {archived.length > 0 && (
        <details className={`${ui.card} ${ui.archived}`}>
          <summary>Arquivadas ({archived.length})</summary>
          <ul className={styles.list} aria-label="Categorias arquivadas">
            {archived.map((category) => (
              <li key={category.id} className={styles.archivedRow}>
                <Link to={`/categorias/${category.id}`}>{category.name}</Link>
                <button
                  type="button"
                  className={ui.secondary}
                  aria-label={`Reativar ${category.name}`}
                  onClick={() => reactivate(category.id)}
                  disabled={!online || pendingId !== null}
                >
                  Reativar
                </button>
              </li>
            ))}
          </ul>
        </details>
      )}
    </div>
  )
}
