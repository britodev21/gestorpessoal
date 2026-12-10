import { useCallback, useMemo, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { ConfirmAction } from '../../components/ConfirmAction'
import { FormAlert } from '../../components/FormAlert'
import { FormField } from '../../components/FormField'
import { SelectField } from '../../components/SelectField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createCategoryApi, type CategoryApi } from '../../services/categoryApi'
import type { Category, CategoryType } from '../../services/types'
import { CATEGORY_COLORS } from './categoryColors'
import { CATEGORY_ICONS, FALLBACK_ICON } from './categoryIcons'
import { CATEGORY_TYPES, categoryTypeFromQuery } from './categoryTypes'
import styles from './Categories.module.css'

/** /categorias/nova (?tipo=INCOME) e /categorias/:id. */
export function CategoryFormPage() {
  const { id } = useParams()
  const [searchParams] = useSearchParams()
  const { api } = useAuth()
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const load = useCallback(() => (id ? categoryApi.getCategory(id) : Promise.resolve(null)), [categoryApi, id])
  const { state } = useTenantData(load)
  const newType = categoryTypeFromQuery(searchParams.get('tipo'))

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>{id ? 'Editar categoria' : 'Nova categoria'}</h1>
        <Link to="/categorias">Voltar para categorias</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && (
        <CategoryForm key={state.data?.id ?? 'nova'} initial={state.data} newType={newType} categoryApi={categoryApi} />
      )}
    </div>
  )
}

interface CategoryFormProps {
  initial: Category | null
  newType: CategoryType
  categoryApi: CategoryApi
}

function CategoryForm({ initial, newType, categoryApi }: CategoryFormProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const [category, setCategory] = useState(initial)
  const [name, setName] = useState(initial?.name ?? '')
  const [type, setType] = useState<CategoryType>(initial?.type ?? newType)
  const [color, setColor] = useState(initial?.color ?? CATEGORY_COLORS[0])
  const [icon, setIcon] = useState(initial?.icon ?? FALLBACK_ICON)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)
  const reactivatingRef = useRef(false)
  const [reactivating, setReactivating] = useState(false)
  const archived = category !== null && !category.active
  const locked = archived || !online || saving
  // Uma cor fora da paleta (gravada por outro meio) continua selecionável.
  const colors = CATEGORY_COLORS.some((option) => option.toLowerCase() === color.toLowerCase())
    ? CATEGORY_COLORS
    : [color, ...CATEGORY_COLORS]

  function backToList(categoryType: CategoryType) {
    navigate(`/categorias?tipo=${categoryType}`)
  }

  function showError(error: unknown) {
    const errors = fieldErrorsOf(error)
    setFieldErrors(errors)
    setFormError(Object.keys(errors).length > 0 ? null : toFormError(error))
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (!name.trim()) {
      setFieldErrors({ name: 'Informe o nome.' })
      return
    }
    setFieldErrors({})
    setFormError(null)
    const input = { name: name.trim(), type, color, icon }
    setSaving(true)
    try {
      if (category) {
        await categoryApi.updateCategory(category.id, input)
      } else {
        await categoryApi.createCategory(input)
      }
      backToList(type)
    } catch (error) {
      showError(error)
      setSaving(false)
    }
  }

  async function archive() {
    if (!category) return
    try {
      await categoryApi.archiveCategory(category.id)
      backToList(category.type)
    } catch (error) {
      showError(error)
    }
  }

  async function remove() {
    if (!category) return
    try {
      await categoryApi.deleteCategory(category.id)
      backToList(category.type)
    } catch (error) {
      showError(error)
    }
  }

  async function reactivate() {
    // O ref barra o segundo clique antes de o botão ser desabilitado na tela.
    if (!category || reactivatingRef.current) return
    reactivatingRef.current = true
    setReactivating(true)
    try {
      setCategory(await categoryApi.reactivateCategory(category.id))
      setFormError(null)
    } catch (error) {
      showError(error)
    } finally {
      reactivatingRef.current = false
      setReactivating(false)
    }
  }

  return (
    <section className={ui.card}>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {archived && (
          <div className={ui.notice}>
            <p className={ui.muted}>Categoria arquivada. Reative para editar.</p>
          </div>
        )}
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}

        <FormField label="Nome" value={name} onChange={(e) => setName(e.target.value)} maxLength={60}
          error={fieldErrors.name} disabled={archived} autoComplete="off" />
        <SelectField label="Tipo" value={type} onChange={(e) => setType(e.target.value as CategoryType)}
          error={fieldErrors.type} disabled={archived}>
          {CATEGORY_TYPES.map((option) => <option key={option.type} value={option.type}>{option.label}</option>)}
        </SelectField>

        <fieldset className={styles.choices} disabled={archived}>
          <legend className={styles.legend}>Cor</legend>
          <div className={styles.grid}>
            {colors.map((option) => (
              <label key={option} className={styles.choice}>
                <input type="radio" name="color" value={option} aria-label={option}
                  checked={option.toLowerCase() === color.toLowerCase()} onChange={() => setColor(option)} />
                <span className={styles.swatch} style={{ background: option }} aria-hidden="true" />
              </label>
            ))}
          </div>
          {fieldErrors.color && <p className={ui.muted}>{fieldErrors.color}</p>}
        </fieldset>

        <fieldset className={styles.choices} disabled={archived}>
          <legend className={styles.legend}>Ícone</legend>
          <div className={styles.grid}>
            {CATEGORY_ICONS.map(({ name: iconName, label, Icon }) => (
              <label key={iconName} className={`${styles.choice} ${styles.iconChoice}`} title={label}>
                <input type="radio" name="icon" value={iconName} aria-label={label}
                  checked={iconName === icon} onChange={() => setIcon(iconName)} />
                <Icon size={20} aria-hidden="true" color={iconName === icon ? color : undefined} />
              </label>
            ))}
          </div>
          {fieldErrors.icon && <p className={ui.muted}>{fieldErrors.icon}</p>}
        </fieldset>

        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={locked}>Salvar</button>
          {archived && (
            <button type="button" className={ui.secondary} onClick={reactivate}
              disabled={!online || reactivating}>Reativar</button>
          )}
        </div>
      </form>

      {category && (
        <div className={`${ui.actions} ${ui.dangerZone}`}>
          {!archived && (
            <ConfirmAction label="Arquivar" confirmLabel="Confirmar arquivamento"
              message={`Arquivar a categoria ${category.name}?`} onConfirm={archive} disabled={!online} />
          )}
          <ConfirmAction label="Excluir" confirmLabel="Excluir definitivamente"
            message={`Excluir a categoria ${category.name}? Essa ação não pode ser desfeita.`} onConfirm={remove}
            disabled={!online} />
        </div>
      )}
    </section>
  )
}
