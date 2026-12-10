import { useCallback, useMemo, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { FormField } from '../../components/FormField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { formatDate, todayIn } from '../../services/dates'
import { formatMoney, formatMoneyInput, fromCents, parseMoneyInput, toCents } from '../../services/money'
import { createTransactionApi, type TransactionApi } from '../../services/transactionApi'
import type { Transaction } from '../../services/types'

/** /movimentacoes/:id/estornar: estorno total ou parcial de uma compra no cartão (§10.12, RN-110 a RN-112). */
export function RefundPage() {
  const { id = '' } = useParams()
  const { api } = useAuth()
  const transactionApi = useMemo(() => createTransactionApi(api), [api])
  const load = useCallback(() => transactionApi.getTransaction(id), [transactionApi, id])
  const { state } = useTenantData(load)

  return (
    <div className={ui.page}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>Estornar compra</h1>
        <Link to={`/movimentacoes/${id}`}>Voltar para a compra</Link>
      </header>
      {state.status === 'loading' && <p className={ui.muted} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert title={state.error.title} detail={state.error.detail} />}
      {state.status === 'ready' && <RefundForm purchase={state.data} transactionApi={transactionApi} />}
    </div>
  )
}

function RefundForm({ purchase, transactionApi }: { purchase: Transaction; transactionApi: TransactionApi }) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { activeTenant } = useAuth()
  const refunded = purchase.refundedAmount ?? '0.00'
  const left = fromCents(toCents(purchase.amount) - toCents(refunded))
  const [amount, setAmount] = useState(formatMoneyInput(left))
  const [date, setDate] = useState(todayIn(activeTenant?.timezone))
  const [description, setDescription] = useState('')
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const value = amount.trim() ? parseMoneyInput(amount) : null
    const errors: Record<string, string> = {}
    if (!amount.trim()) errors.amount = 'Informe o valor.'
    else if (value === null || toCents(value) <= 0n) errors.amount = 'Informe um valor maior que zero.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0 || value === null) return
    setSaving(true)
    try {
      await transactionApi.refund(purchase.id, { amount: value, date, description: description.trim() || null })
      navigate(`/movimentacoes/${purchase.id}`)
    } catch (error) {
      const errors = fieldErrorsOf(error)
      setFieldErrors(errors)
      setFormError(Object.keys(errors).length > 0 ? null : toFormError(error))
      setSaving(false)
    }
  }

  return (
    <section className={ui.card}>
      <p>{purchase.description} · {formatMoney(purchase.amount)} em {formatDate(purchase.date)}</p>
      {toCents(refunded) > 0n && <p className={ui.muted}>Já estornado: {formatMoney(refunded)}</p>}
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {formError && <FormAlert title={formError.title} detail={formError.detail} />}
        <FormField label="Valor" value={amount} onChange={(e) => setAmount(e.target.value)} inputMode="decimal"
          placeholder="0,00" error={fieldErrors.amount} autoComplete="off" />
        <FormField label="Data" type="date" value={date} onChange={(e) => setDate(e.target.value)}
          error={fieldErrors.date} />
        <FormField label="Descrição (opcional)" value={description} onChange={(e) => setDescription(e.target.value)}
          maxLength={255} placeholder={`Estorno: ${purchase.description}`} error={fieldErrors.description}
          autoComplete="off" />
        <p className={ui.muted}>
          O estorno volta para o cartão na fatura da data dele e desconta o gasto da categoria.
        </p>
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={!online || saving}>Estornar</button>
        </div>
      </form>
    </section>
  )
}
