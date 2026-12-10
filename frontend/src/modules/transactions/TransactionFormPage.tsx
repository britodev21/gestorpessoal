import { useCallback, useEffect, useId, useMemo, useRef, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { fieldErrorsOf, toFormError, type FormError } from '../../components/apiErrors'
import { FormAlert } from '../../components/FormAlert'
import { FormField } from '../../components/FormField'
import { SelectField } from '../../components/SelectField'
import { TextAreaField } from '../../components/TextAreaField'
import ui from '../../components/ui.module.css'
import { useAuth } from '../../contexts/useAuth'
import { useOnlineStatus } from '../../hooks/useOnlineStatus'
import { useTenantData } from '../../hooks/useTenantData'
import { createAccountApi } from '../../services/accountApi'
import { createCategoryApi } from '../../services/categoryApi'
import { createCreditCardApi } from '../../services/creditCardApi'
import { createScheduleApi, type ScheduleApi } from '../../services/scheduleApi'
import { formatDate, formatInstantDate, todayIn } from '../../services/dates'
import { announceLaunch } from '../../services/launch'
import { formatMoney, formatMoneyInput, parseMoneyInput, toCents, withSign } from '../../services/money'
import { createTransactionApi, type TransactionApi } from '../../services/transactionApi'
import type {
  Account, Category, CreditCard, PaymentMethod, ScheduledEntry, Transaction, TransactionInput, TransactionType,
} from '../../services/types'
import { dayMonth, monthLabel, shortMonthLabel } from '../cards/cardLabels'
import { dueDate, purchaseMonths } from '../cards/invoiceCalendar'
import { splitInstallments } from '../schedule/installmentSplit'
import {
  PAYMENT_METHOD_LABELS, PAYMENT_METHOD_OPTIONS, TRANSACTION_TYPE_LABELS, TRANSACTION_TYPES, transactionTypeFromQuery,
} from './transactionTypes'
import styles from './Transactions.module.css'

/** Lançar, editar ou cancelar uma movimentação (architecture.md §10.3). */
export function TransactionFormPage() {
  const { id } = useParams()
  const [searchParams] = useSearchParams()
  const { api } = useAuth()
  const transactionApi = useMemo(() => createTransactionApi(api), [api])
  const accountApi = useMemo(() => createAccountApi(api), [api])
  const categoryApi = useMemo(() => createCategoryApi(api), [api])
  const scheduleApi = useMemo(() => createScheduleApi(api), [api])
  const cardApi = useMemo(() => createCreditCardApi(api), [api])
  const load = useCallback(() => Promise.all([
    accountApi.listAccounts(),
    categoryApi.listCategories(),
    id ? transactionApi.getTransaction(id) : Promise.resolve(null),
    cardApi.listCards(),
  ]), [accountApi, categoryApi, transactionApi, cardApi, id])
  const { state } = useTenantData(load)
  const transaction = state.status === 'ready' ? state.data[2] : null
  // O saldo inicial tem formulário próprio: na criação vem pela URL (aberto pela conta); na edição, pelo tipo.
  const opening = id ? transaction?.type === 'OPENING_BALANCE' : searchParams.get('tipo') === 'OPENING_BALANCE'
  const canceled = transaction?.status === 'CANCELED'
  const title = opening ? (canceled ? 'Saldo inicial cancelado' : 'Saldo inicial')
    : !id ? 'Nova movimentação' : canceled ? 'Movimentação cancelada' : 'Editar movimentação'

  return (
    <div className={`${ui.page} ${ui.narrow}`}>
      <header className={ui.headerRow}>
        <h1 className={ui.title}>{title}</h1>
        <Link to="/movimentacoes">Voltar para movimentações</Link>
      </header>
      {state.status === 'loading' && <p className={ui.loading} role="status">Carregando…</p>}
      {state.status === 'error' && <FormAlert {...state.error} />}
      {state.status === 'ready' && opening && (
        <OpeningBalanceForm key={transaction?.id ?? 'novo-saldo'} initial={transaction} accounts={state.data[0]}
          accountId={transaction?.accountId ?? searchParams.get('conta')} transactionApi={transactionApi} />
      )}
      {state.status === 'ready' && !opening && (
        <TransactionForm key={transaction?.id ?? 'nova'} initial={transaction} accounts={state.data[0]}
          cards={state.data[3]} categories={state.data[1]} initialType={transactionTypeFromQuery(searchParams.get('tipo'))}
          initialAccountId={searchParams.get('conta')}
          transactionApi={transactionApi} scheduleApi={scheduleApi} />
      )}
    </div>
  )
}

/** Volta para a lista no mês da movimentação. */
function listPathFor(date: string) {
  return `/movimentacoes?mes=${date.slice(0, 7)}`
}

interface TransactionFormProps {
  initial: Transaction | null
  accounts: Account[]
  cards: CreditCard[]
  categories: Category[]
  initialType: TransactionType | null
  /** A conta vinda da URL ("Nova compra" no cartão, ?conta=); só vale se for uma conta ativa. */
  initialAccountId: string | null
  transactionApi: TransactionApi
  scheduleApi: ScheduleApi
}

/** Compra no cartão: de 1 a 48 parcelas (§12 item 75). */
const MAX_CARD_INSTALLMENTS = 48

/**
 * Em que fatura cai a compra (RN-93), e em quanto fica cada parcela (RN-32): "Cai na fatura de março (vence 10/03)"
 * ou "Cai nas faturas de março a dezembro: 10x de R$ 120,00". Quem decide é o servidor; isto é só a dica.
 */
function purchaseHint(card: CreditCard, date: string, count: number, amount: string | null, today: string): string {
  const months = purchaseMonths(card, date, count)
  const first = months[0]
  if (count === 1) {
    const due = first === card.currentInvoice.month ? card.currentInvoice.dueDate : dueDate(first, card.dueDay)
    return `Cai na fatura de ${shortMonthLabel(first, today)} (vence ${dayMonth(due)})`
  }
  const range = `Cai nas faturas de ${shortMonthLabel(first, today)} a ${shortMonthLabel(months[count - 1], today)}`
  const split = amount !== null && !amount.startsWith('-') && amount !== '0.00'
    ? splitInstallments('total', amount, count, `${first}-01`) : null
  if (!split) return range
  const head = split.parts[0].amount
  const tail = split.parts[1].amount
  return head === tail
    ? `${range}: ${count}x de ${formatMoney(tail)}`
    : `${range}: ${formatMoney(head)} na 1ª e ${count - 1}x de ${formatMoney(tail)}`
}

/** "dd/mm" de uma data da API, para as frases curtas da sugestão. */
function dayAndMonth(isoDate: string) {
  return formatDate(isoDate).slice(0, 5)
}

function TransactionForm({
  initial, accounts, cards, categories, initialType, initialAccountId, transactionApi, scheduleApi,
}: TransactionFormProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { activeTenant } = useAuth()
  const timeZone = activeTenant?.timezone
  const today = todayIn(timeZone)
  const activeAccounts = accounts.filter((account) => account.active)

  const [type, setType] = useState<TransactionType>(initial?.type ?? initialType ?? 'EXPENSE')
  const [amount, setAmount] = useState(initial ? formatMoneyInput(initial.amount) : '')
  const [date, setDate] = useState(initial?.date ?? today)
  // Com uma conta só, ela já vem escolhida; com várias, a pessoa escolhe (evita lançar na conta errada).
  const fromUrl = activeAccounts.find((account) => account.id === initialAccountId)?.id
  const [accountId, setAccountId] = useState(
    initial?.accountId ?? fromUrl ?? (activeAccounts.length === 1 ? activeAccounts[0].id : ''))
  const [destinationId, setDestinationId] = useState(initial?.destinationAccountId ?? '')
  const [categoryId, setCategoryId] = useState(initial?.categoryId ?? '')
  const [description, setDescription] = useState(initial?.description ?? '')
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod | ''>(initial?.paymentMethod ?? '')
  const [notes, setNotes] = useState(initial?.notes ?? '')
  const [installments, setInstallments] = useState(String(initial?.installmentCount ?? 1))
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)
  const submitting = useRef(false)

  const accountOf = (id: string | null) => accounts.find((account) => account.id === id)
  const canceled = initial?.status === 'CANCELED'
  const archivedAccount = initial
    ? [initial.accountId, initial.destinationAccountId].map(accountOf).find((account) => account && !account.active)
    : undefined
  const readOnly = canceled || archivedAccount !== undefined
  const transfer = type === 'TRANSFER'
  // Quitação: tipo, conta e valor vêm dos lançamentos que ela quitou; não tem categoria (RN-09).
  const settlement = (initial?.allocations ?? []).length > 0
  // Compra no cartão: despesa na conta de um cartão (RN-91). Na edição, só descrição, categoria e observações
  // mudam, porque valor, data, conta e parcelas definem as faturas (decisão 76).
  const cardOf = (id: string | null) => cards.find((card) => card.accountId === id)
  const wasPurchase = initial !== null && initial.installmentCount !== null
  // Veio de um extrato: valor, data, tipo e contas formam o fingerprint e não mudam (RN-59).
  const imported = initial?.imported === true
  // Estorno (RN-113) e dinheiro de empréstimo (RN-101): só a descrição e as observações mudam.
  const loanIn = initial?.type === 'LOAN_DISBURSEMENT'
  const refund = initial?.type === 'REFUND' || loanIn
  const card = type === 'EXPENSE' ? cardOf(accountId) : undefined
  const purchase = card !== undefined
  const installmentCount = Number(installments)
  const validInstallments = Number.isInteger(installmentCount) && installmentCount >= 1
    && installmentCount <= MAX_CARD_INSTALLMENTS

  // Sugestão de quitação (RN-19): ao lançar receita ou despesa com valor e data, procura um lançamento
  // previsto em aberto parecido. A resposta vale só para o valor, a data e o tipo em que foi pedida.
  const parsedAmount = parseMoneyInput(amount)
  const suggestionKey = !initial && !purchase && (type === 'EXPENSE' || type === 'INCOME') && parsedAmount !== null
    && !parsedAmount.startsWith('-') && parsedAmount !== '0.00' && date !== ''
    ? `${type}|${parsedAmount}|${date}` : null
  const [matches, setMatches] = useState<{ key: string; entries: ScheduledEntry[] } | null>(null)
  const [dismissed, setDismissed] = useState<string | null>(null)
  const [choice, setChoice] = useState<{ key: string; entry: ScheduledEntry } | null>(null)
  useEffect(() => {
    if (!suggestionKey || parsedAmount === null) return
    let active = true
    const timer = setTimeout(() => {
      scheduleApi.matches(type === 'EXPENSE' ? 'OUT' : 'IN', parsedAmount, date)
        .then((entries) => {
          if (active) setMatches({ key: suggestionKey, entries })
        })
        .catch(() => undefined)
    }, 300)
    return () => {
      active = false
      clearTimeout(timer)
    }
  }, [scheduleApi, suggestionKey, type, parsedAmount, date])
  const settling = choice && choice.key === suggestionKey ? choice.entry : null
  const suggestions = !settling && matches && matches.key === suggestionKey && dismissed !== suggestionKey
    ? matches.entries : []
  const noun = type === 'EXPENSE' ? 'pagamento' : 'recebimento'

  const usedByInitial = (account: Account) =>
    account.id === initial?.accountId || account.id === initial?.destinationAccountId
  // A conta do cartão só recebe compras: despesa nova, ou a própria compra na edição (decisão 79).
  const accountOptions = accounts.filter((account) => (account.active || usedByInitial(account))
    && (account.type !== 'CREDIT_CARD' || usedByInitial(account) || (type === 'EXPENSE' && !initial)))
  const accountLabel = (account: Account) => `${account.name}${account.type === 'CREDIT_CARD' ? ' (cartão)' : ''}`
    + (account.active ? '' : ' (arquivada)')
  const hint = purchase && card && !initial && validInstallments && date
    ? purchaseHint(card, date, installmentCount, parsedAmount, today) : null
  const overLimit = purchase && card && !initial && parsedAmount !== null && !parsedAmount.startsWith('-')
    && toCents(parsedAmount) > toCents(card.available)
  const categoryOptions = categories.filter((category) =>
    category.type === (refund ? 'EXPENSE' : type) && (category.active || category.id === initial?.categoryId))
  const paymentOptions: PaymentMethod[] = initial?.paymentMethod === 'CREDIT_CARD'
    ? [...PAYMENT_METHOD_OPTIONS, 'CREDIT_CARD'] : PAYMENT_METHOD_OPTIONS
  // Data do saldo inicial de uma das contas, quando a movimentação fica antes dela (vira histórico, RN-03).
  const startsLater = [accountId, transfer ? destinationId : '']
    .map((id) => accountOf(id)?.openingBalance?.date)
    .find((since) => since !== undefined && date !== '' && date < since)

  function showError(error: unknown) {
    const errors = fieldErrorsOf(error)
    setFieldErrors(errors)
    setFormError(Object.keys(errors).length > 0 ? null : toFormError(error))
  }

  function changeType(next: TransactionType) {
    if (next !== type) setCategoryId('')
    // Só a despesa usa a conta do cartão.
    if (next !== 'EXPENSE' && cardOf(accountId)) setAccountId('')
    setType(next)
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const form = event.currentTarget
    // O ref barra o segundo envio antes de o botão ser desabilitado na tela.
    if (submitting.current) return
    const errors: Record<string, string> = {}
    const parsed = parseMoneyInput(amount)
    if (!amount.trim()) errors.amount = 'Informe o valor.'
    else if (parsed === null) errors.amount = 'Valor inválido. Use o formato 1.234,56.'
    else if (parsed.startsWith('-') || parsed === '0.00') errors.amount = 'O valor deve ser maior que zero.'
    if (!date) errors.date = 'Informe a data.'
    else if (date > today) errors.date = 'A data não pode estar no futuro.'
    if (!accountId) errors.accountId = 'Escolha a conta.'
    if (transfer) {
      if (!destinationId) errors.destinationAccountId = 'Escolha a conta de destino.'
      else if (destinationId === accountId) errors.destinationAccountId = 'Escolha uma conta diferente da de origem.'
    } else if (!categoryId && !settlement && !settling) {
      errors.categoryId = 'Escolha a categoria.'
    }
    if (!description.trim()) errors.description = 'Informe a descrição.'
    if (purchase && !wasPurchase && !validInstallments) errors.installmentCount = 'Use de 1 a 48 parcelas.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0 || parsed === null) return

    const cardPurchase = purchase || wasPurchase
    const input: TransactionInput = {
      type,
      accountId,
      destinationAccountId: transfer ? destinationId : null,
      categoryId: transfer || settlement ? null : categoryId,
      amount: parsed,
      date,
      description: description.trim(),
      // Na compra no cartão, o meio de pagamento é o cartão (o servidor grava).
      paymentMethod: cardPurchase ? null : paymentMethod || null,
      notes: notes.trim() || null,
      ...(cardPurchase ? { installmentCount: initial?.installmentCount ?? installmentCount } : {}),
    }
    submitting.current = true
    setSaving(true)
    try {
      if (initial) {
        await transactionApi.updateTransaction(initial.id, input)
      } else if (settling) {
        await scheduleApi.settle({
          accountId, date, description: input.description, paymentMethod: input.paymentMethod, notes: input.notes,
          allocations: [{ scheduledEntryId: settling.id, amount: parsed, interestAmount: null, discountAmount: null }],
        })
      } else {
        await transactionApi.createTransaction(input)
      }
      // Lançamento novo (não a edição): a bolinha do "+" decola (§10.18).
      if (!initial) announceLaunch(form.querySelector('button[type="submit"]'))
      navigate(listPathFor(date))
    } catch (error) {
      showError(error)
      submitting.current = false
      setSaving(false)
    }
  }

  if (!initial && activeAccounts.length === 0) {
    return (
      <section className={`${ui.card} ${ui.empty}`}>
        <p className={ui.muted}>Crie uma conta antes de lançar movimentações.</p>
        <Link to="/contas/nova" className={ui.primary}>Criar conta</Link>
      </section>
    )
  }

  return (
    <section className={ui.card}>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {canceled && initial?.canceledAt && (
          <div className={ui.notice}>
            <p className={ui.muted}>
              Cancelada em {formatInstantDate(initial.canceledAt, timeZone)}. Motivo: {initial.cancelReason}
            </p>
          </div>
        )}
        {!canceled && archivedAccount && (
          <div className={ui.notice}>
            <p className={ui.muted}>
              A conta {archivedAccount.name} está arquivada. Reative-a para alterar esta movimentação.
            </p>
          </div>
        )}
        {formError && <FormAlert {...formError} />}

        {settlement && initial && <SettledEntries transaction={initial} />}
        {wasPurchase && initial && <PurchaseInvoices transaction={initial} />}
        {wasPurchase && initial && !canceled && <RefundLink purchase={initial} />}
        {imported && <p className={ui.notice}>Veio de um extrato: valor, data, tipo e conta não mudam.</p>}
        {loanIn && (
          <p className={ui.notice}>
            Dinheiro de um empréstimo: só a descrição e as observações mudam. Para desfazer, cancele o contrato.{' '}
            <Link to="/previstos/emprestimos">Ver empréstimos</Link>
          </p>
        )}
        {refund && initial?.refundedTransactionId && (
          <p className={ui.notice}>
            Estorno de uma compra no cartão: só a descrição e as observações mudam.{' '}
            <Link to={`/movimentacoes/${initial.refundedTransactionId}`}>Ver a compra</Link>
          </p>
        )}

        {!refund && (
          <fieldset className={styles.typeChoice} disabled={readOnly || settlement || wasPurchase || imported}>
            <legend>Tipo</legend>
            <div className={styles.typeTrack}>
              {TRANSACTION_TYPES.map((option) => (
                <label key={option} className={styles.typeOption}>
                  <input type="radio" name="type" value={option} checked={type === option} onChange={() => changeType(option)} />
                  {TRANSACTION_TYPE_LABELS[option]}
                </label>
              ))}
            </div>
          </fieldset>
        )}

        <FormField label="Valor" value={amount} onChange={(e) => setAmount(e.target.value)} inputMode="decimal"
          placeholder="0,00" error={fieldErrors.amount ?? fieldErrors['allocations[0].amount']}
          disabled={readOnly || settlement || wasPurchase || imported || refund} autoComplete="off" />
        <FormField label="Data" type="date" value={date} max={today} onChange={(e) => setDate(e.target.value)}
          error={fieldErrors.date} disabled={readOnly || wasPurchase || imported || refund} />
        {startsLater && !readOnly && (
          <p className={ui.notice}>
            Esta data é anterior ao saldo inicial da conta ({formatDate(startsLater)}). A
            movimentação fica no histórico e não altera o saldo atual.
          </p>
        )}

        <SelectField label={transfer ? 'De' : 'Conta'} value={accountId} onChange={(e) => setAccountId(e.target.value)}
          error={fieldErrors.accountId} disabled={readOnly || settlement || wasPurchase || imported || refund}>
          <option value="">Escolha a conta</option>
          {accountOptions.map((account) => (
            <option key={account.id} value={account.id}>{accountLabel(account)}</option>
          ))}
        </SelectField>
        {(purchase || wasPurchase) && (
          <FormField label="Parcelas" value={installments} onChange={(e) => setInstallments(e.target.value)}
            inputMode="numeric" maxLength={2} error={fieldErrors.installmentCount}
            disabled={readOnly || wasPurchase} autoComplete="off" />
        )}
        {hint && <p className={styles.hint}>{hint}</p>}
        {overLimit && card && (
          <p className={ui.notice}>
            Passa do disponível no cartão ({formatMoney(card.available)}). A compra é registrada mesmo assim.
          </p>
        )}
        {transfer && (
          <SelectField label="Para" value={destinationId} onChange={(e) => setDestinationId(e.target.value)}
            error={fieldErrors.destinationAccountId} disabled={readOnly || imported}>
            <option value="">Escolha a conta de destino</option>
            {accountOptions.map((account) => (
              <option key={account.id} value={account.id}>{accountLabel(account)}</option>
            ))}
          </SelectField>
        )}
        {suggestions.length > 0 && suggestionKey && (
          <div className={ui.notice} role="group" aria-label="Sugestão de quitação">
            {suggestions.length === 1 ? (
              <>
                <p>É o {noun} de &apos;{suggestions[0].description}&apos; (vence {dayAndMonth(suggestions[0].dueDate)})?</p>
                <div className={ui.actions}>
                  <button type="button" className={ui.primary}
                    onClick={() => setChoice({ key: suggestionKey, entry: suggestions[0] })}>Sim, quitar</button>
                  <button type="button" className={ui.secondary} onClick={() => setDismissed(suggestionKey)}>Não</button>
                </div>
              </>
            ) : (
              <>
                <p>É o {noun} de um destes?</p>
                <div className={ui.actions}>
                  {suggestions.map((entry) => (
                    <button key={entry.id} type="button" className={ui.secondary}
                      onClick={() => setChoice({ key: suggestionKey, entry })}>
                      {entry.description} (vence {dayAndMonth(entry.dueDate)})
                    </button>
                  ))}
                  <button type="button" className={ui.secondary} onClick={() => setDismissed(suggestionKey)}>Não</button>
                </div>
              </>
            )}
          </div>
        )}
        {settling && (
          <div className={ui.notice}>
            <p>Vai quitar &apos;{settling.description}&apos; (vence {dayAndMonth(settling.dueDate)}).</p>
            {/* Erro da quitação vindo do servidor: o lançamento pode ter sido quitado ou cancelado em outra aba. */}
            {fieldErrors['allocations[0].scheduledEntryId'] && (
              <p className={ui.negative}>{fieldErrors['allocations[0].scheduledEntryId']}</p>
            )}
            <button type="button" className={ui.secondary} onClick={() => setChoice(null)}>Não é este</button>
          </div>
        )}
        {!transfer && !settlement && !settling && !loanIn && (
          <SelectField label="Categoria" value={categoryId} onChange={(e) => setCategoryId(e.target.value)}
            error={fieldErrors.categoryId} disabled={readOnly || refund}>
            <option value="">Escolha a categoria</option>
            {categoryOptions.map((category) => (
              <option key={category.id} value={category.id}>
                {category.active ? category.name : `${category.name} (arquivada)`}
              </option>
            ))}
          </SelectField>
        )}

        <FormField label="Descrição" value={description} onChange={(e) => setDescription(e.target.value)}
          maxLength={255} error={fieldErrors.description} disabled={readOnly} autoComplete="off" />
        {!purchase && !wasPurchase && !refund && (
          <SelectField label="Meio de pagamento" value={paymentMethod}
            onChange={(e) => setPaymentMethod(e.target.value as PaymentMethod | '')} error={fieldErrors.paymentMethod}
            disabled={readOnly}>
            <option value="">Não informado</option>
            {paymentOptions.map((option) => (
              <option key={option} value={option}>{PAYMENT_METHOD_LABELS[option]}</option>
            ))}
          </SelectField>
        )}
        <TextAreaField label="Observações" value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={1000}
          error={fieldErrors.notes} disabled={readOnly} />

        {!readOnly && (
          <div className={ui.actions}>
            <button type="submit" className={ui.primary} aria-busy={saving || undefined} disabled={!online || saving}>Salvar</button>
          </div>
        )}
      </form>

      {initial && !readOnly && !loanIn && (
        <CancelSection transaction={initial} transactionApi={transactionApi} onError={showError} />
      )}
    </section>
  )
}

/** Os lançamentos previstos que a quitação quitou, com link para cada um (RN-15). */
function SettledEntries({ transaction }: { transaction: Transaction }) {
  const titleId = useId()
  return (
    <section className={ui.infoBlock} aria-labelledby={titleId}>
      <h2 id={titleId} className={ui.subtitle}>Quitação de</h2>
      <ul>
        {transaction.allocations.map((allocation) => (
          <li key={allocation.scheduledEntryId}>
            <Link to={`/previstos/${allocation.scheduledEntryId}`}>{allocation.description}</Link>
          </li>
        ))}
      </ul>
      <p className={ui.muted}>Tipo, conta e valor vêm dos lançamentos. Para mudar, cancele e registre de novo.</p>
    </section>
  )
}

/** As faturas em que a compra no cartão caiu, com link para cada uma (§10.6). */
function PurchaseInvoices({ transaction }: { transaction: Transaction }) {
  const titleId = useId()
  return (
    <section className={ui.infoBlock} aria-labelledby={titleId}>
      <h2 id={titleId} className={ui.subtitle}>Compra no cartão</h2>
      <p className={ui.muted}>Valor, data, conta e parcelas não mudam. Para corrigir, cancele e lance de novo.</p>
      <p>
        Faturas:{' '}
        {transaction.invoices.map((month, index) => (
          <span key={month}>
            {index > 0 && ', '}
            <Link to={`/cartoes/${transaction.creditCardId}/faturas/${month}`}>{monthLabel(month)}</Link>
          </span>
        ))}
      </p>
    </section>
  )
}

interface OpeningBalanceFormProps {
  initial: Transaction | null
  accounts: Account[]
  accountId: string | null
  transactionApi: TransactionApi
}

/**
 * Saldo inicial de uma conta (RN-03): quanto ela tinha no início de um dia. Não é receita nem despesa,
 * pode ser zero ou negativo e não muda de conta. Criado logo depois da conta; editado e cancelado como as
 * outras movimentações.
 */
function OpeningBalanceForm({ initial, accounts, accountId, transactionApi }: OpeningBalanceFormProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const { activeTenant } = useAuth()
  const timeZone = activeTenant?.timezone
  const today = todayIn(timeZone)
  const account = accounts.find((option) => option.id === accountId)

  // O teclado numérico do celular não tem sinal de menos: o valor é digitado sem sinal e o sinal vem da opção.
  const [amount, setAmount] = useState(initial ? formatMoneyInput(initial.amount.replace(/^-/, '')) : '')
  const [negative, setNegative] = useState(initial?.amount.startsWith('-') ?? false)
  const [date, setDate] = useState(initial?.date ?? today)
  const [notes, setNotes] = useState(initial?.notes ?? '')
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<FormError | null>(null)
  const [saving, setSaving] = useState(false)
  const submitting = useRef(false)

  const canceled = initial?.status === 'CANCELED'
  const archived = account !== undefined && !account.active
  const readOnly = canceled || archived

  function showError(error: unknown) {
    const errors = fieldErrorsOf(error)
    setFieldErrors(errors)
    setFormError(Object.keys(errors).length > 0 ? null : toFormError(error))
  }

  if (!initial && (!account || !account.active)) {
    return (
      <section className={`${ui.card} ${ui.empty}`}>
        <p className={ui.muted}>Conta não encontrada ou arquivada.</p>
        <Link to="/contas">Voltar para contas</Link>
      </section>
    )
  }
  if (!initial && account?.openingBalance) {
    return (
      <section className={`${ui.card} ${ui.empty}`}>
        <p className={ui.muted}>Esta conta já tem saldo inicial.</p>
        <Link to={`/movimentacoes/${account.openingBalance.transactionId}`}>Ver saldo inicial</Link>
      </section>
    )
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    const form = event.currentTarget
    // O ref barra o segundo envio antes de o botão ser desabilitado na tela.
    if (submitting.current || !accountId) return
    const errors: Record<string, string> = {}
    const parsed = parseMoneyInput(amount)
    if (!amount.trim()) errors.amount = 'Informe o valor.'
    else if (parsed === null) errors.amount = 'Valor inválido. Use o formato 1.234,56.'
    if (!date) errors.date = 'Informe a data.'
    else if (date > today) errors.date = 'A data não pode estar no futuro.'
    setFieldErrors(errors)
    setFormError(null)
    if (Object.keys(errors).length > 0 || parsed === null) return

    const input: TransactionInput = {
      type: 'OPENING_BALANCE',
      accountId,
      destinationAccountId: null,
      categoryId: null,
      amount: withSign(parsed, negative),
      date,
      description: 'Saldo inicial',
      paymentMethod: null,
      notes: notes.trim() || null,
    }
    submitting.current = true
    setSaving(true)
    try {
      if (initial) {
        await transactionApi.updateTransaction(initial.id, input)
        navigate(listPathFor(date))
      } else {
        await transactionApi.createTransaction(input)
        announceLaunch(form.querySelector('button[type="submit"]'))
        navigate('/contas')
      }
    } catch (error) {
      showError(error)
      submitting.current = false
      setSaving(false)
    }
  }

  return (
    <section className={ui.card}>
      <form className={ui.form} onSubmit={handleSubmit} noValidate>
        {canceled && initial?.canceledAt && (
          <div className={ui.notice}>
            <p className={ui.muted}>
              Cancelado em {formatInstantDate(initial.canceledAt, timeZone)}. Motivo: {initial.cancelReason}
            </p>
          </div>
        )}
        {!canceled && archived && (
          <div className={ui.notice}>
            <p className={ui.muted}>A conta {account.name} está arquivada. Reative-a para alterar o saldo inicial.</p>
          </div>
        )}
        {formError && <FormAlert {...formError} />}

        {/* O erro da conta vem do servidor (arquivada ou excluída em outra aba). */}
        <FormField label="Conta" value={account?.name ?? ''} error={fieldErrors.accountId} readOnly disabled />
        <FormField label="Valor" value={amount} onChange={(e) => setAmount(e.target.value)} inputMode="decimal"
          placeholder="0,00" error={fieldErrors.amount} disabled={readOnly} autoComplete="off" />
        <label className={ui.checkbox}>
          <input type="checkbox" checked={negative} onChange={(e) => setNegative(e.target.checked)} disabled={readOnly} />
          Saldo negativo
        </label>
        <FormField label="Saldo em" type="date" value={date} max={today} onChange={(e) => setDate(e.target.value)}
          error={fieldErrors.date} disabled={readOnly} />
        <p className={ui.muted}>
          O saldo no início desse dia. O que for lançado antes dessa data fica só no histórico e não muda o saldo.
        </p>
        <TextAreaField label="Observações" value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={1000}
          error={fieldErrors.notes} disabled={readOnly} />

        {!readOnly && (
          <div className={ui.actions}>
            <button type="submit" className={ui.primary} aria-busy={saving || undefined} disabled={!online || saving}>Salvar</button>
            {!initial && <Link to="/contas" className={ui.secondary}>Agora não</Link>}
          </div>
        )}
      </form>

      {initial && !readOnly && (
        <CancelSection transaction={initial} transactionApi={transactionApi} onError={showError} />
      )}
    </section>
  )
}

interface CancelSectionProps {
  transaction: Transaction
  transactionApi: TransactionApi
  onError: (error: unknown) => void
}

/** Cancelar com motivo obrigatório; não pode ser desfeito (RN-08). */
function CancelSection({ transaction, transactionApi, onError }: CancelSectionProps) {
  const navigate = useNavigate()
  const online = useOnlineStatus()
  const [open, setOpen] = useState(false)
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | undefined>()
  const [busy, setBusy] = useState(false)
  const busyRef = useRef(false)

  async function confirm() {
    if (busyRef.current) return
    if (!reason.trim()) {
      setError('Informe o motivo.')
      return
    }
    busyRef.current = true
    setBusy(true)
    setError(undefined)
    try {
      await transactionApi.cancelTransaction(transaction.id, reason.trim())
      navigate(listPathFor(transaction.date))
    } catch (cancelError) {
      const fields = fieldErrorsOf(cancelError)
      if (fields.reason) setError(fields.reason)
      else onError(cancelError)
      busyRef.current = false
      setBusy(false)
    }
  }

  if (!open) {
    return (
      <div className={`${ui.actions} ${ui.dangerZone}`}>
        <button type="button" className={ui.danger} onClick={() => setOpen(true)} disabled={!online}>
          Cancelar movimentação
        </button>
      </div>
    )
  }
  return (
    <div className={ui.dangerZone} role="group" aria-label="Cancelar movimentação">
      <TextAreaField label="Motivo do cancelamento" value={reason} onChange={(e) => setReason(e.target.value)}
        maxLength={255} error={error} />
      <p className={ui.muted}>A movimentação sai do saldo e dos totais. O cancelamento não pode ser desfeito.</p>
      <div className={ui.actions}>
        <button type="button" className={ui.dangerSolid} onClick={confirm} aria-busy={busy || undefined} disabled={!online || busy}>
          Confirmar cancelamento
        </button>
        <button type="button" className={ui.secondary} onClick={() => setOpen(false)} disabled={busy}>Voltar</button>
      </div>
    </div>
  )
}

/** Compra no cartão: quanto já foi estornado e o "Estornar", enquanto falta algo a estornar (RN-110, RN-111). */
function RefundLink({ purchase }: { purchase: Transaction }) {
  const refunded = purchase.refundedAmount ?? '0.00'
  const left = toCents(purchase.amount) - toCents(refunded)
  return (
    <div className={styles.refund}>
      {toCents(refunded) > 0n && <p className={styles.hint}>Já estornado: {formatMoney(refunded)}</p>}
      {left > 0n && <Link to={`/movimentacoes/${purchase.id}/estornar`} className={ui.secondary}>Estornar</Link>}
    </div>
  )
}
