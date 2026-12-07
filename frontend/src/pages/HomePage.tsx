import { useEffect, useMemo, useState } from 'react'
import { toFormError, type FormError } from '../components/apiErrors'
import { FormAlert } from '../components/FormAlert'
import { useAuth } from '../contexts/useAuth'
import { createCategoryApi } from '../services/categoryApi'
import type { Category, CategoryType } from '../services/types'
import styles from './HomePage.module.css'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; categories: Category[] }
  | { status: 'error'; error: FormError }

/** Resultado do carregamento e o tenant a que ele se refere. */
type Loaded = { tenantId: string; state: LoadState }

const GROUPS: { type: CategoryType; title: string }[] = [
  { type: 'EXPENSE', title: 'Despesas' },
  { type: 'INCOME', title: 'Receitas' },
]

export function HomePage() {
  const { user, activeTenant, api } = useAuth()
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const [loaded, setLoaded] = useState<Loaded | null>(null)
  const tenantId = activeTenant?.tenantId
  // Enquanto o resultado não for do tenant ativo (troca de espaço), mostra carregando.
  const state: LoadState = loaded && loaded.tenantId === tenantId ? loaded.state : { status: 'loading' }

  useEffect(() => {
    if (!tenantId) return
    let cancelled = false
    categoryApi.listCategories()
      .then((categories) => {
        if (!cancelled) setLoaded({ tenantId, state: { status: 'ready', categories } })
      })
      .catch((error: unknown) => {
        if (!cancelled) setLoaded({ tenantId, state: { status: 'error', error: toFormError(error) } })
      })
    return () => {
      cancelled = true
    }
  }, [categoryApi, tenantId])

  const firstName = user?.name.trim().split(/\s+/)[0] ?? ''

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <p className={styles.eyebrow}>{activeTenant?.name}</p>
        <h1 className={styles.title}>Olá, {firstName}</h1>
        <p className={styles.lead}>
          Seu espaço financeiro está pronto. Em breve, contas, movimentações e a agenda de vencimentos aparecem aqui.
        </p>
      </header>

      {!activeTenant && <FormAlert title="Nenhum espaço financeiro" detail="Sua conta não tem um espaço financeiro ativo." />}
      {state.status === 'loading' && activeTenant && <p className={styles.muted} role="status">Carregando categorias…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <div className={styles.grid}>
          {GROUPS.map((group) => (
            <section key={group.type} className={styles.card} aria-labelledby={`grupo-${group.type}`}>
              <h2 id={`grupo-${group.type}`} className={styles.cardTitle}>{group.title}</h2>
              <ul className={styles.list}>
                {state.categories.filter((category) => category.type === group.type).map((category) => (
                  <li key={category.id} className={styles.item}>
                    <span className={styles.dot} style={{ background: category.color }} aria-hidden="true" />
                    {category.name}
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </div>
      )}
    </div>
  )
}
