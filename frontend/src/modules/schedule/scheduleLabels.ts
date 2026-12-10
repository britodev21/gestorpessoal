import type {
  EntryDirection, EntrySituation, EntryStatus, PlanStatus, RecurrenceFrequency, ScheduledEntry,
} from '../../services/types'

/** Frequências na ordem do formulário, com a unidade usada em "A cada quantos …". */
export const FREQUENCIES: { value: RecurrenceFrequency; label: string; unit: string }[] = [
  { value: 'DAILY', label: 'Diária', unit: 'dias' },
  { value: 'WEEKLY', label: 'Semanal', unit: 'semanas' },
  { value: 'MONTHLY', label: 'Mensal', unit: 'meses' },
  { value: 'YEARLY', label: 'Anual', unit: 'anos' },
]

/** Situação do parcelamento (concluído é calculado, §12 item 70). */
export const PLAN_STATUS_LABELS: Record<PlanStatus, string> = {
  ACTIVE: 'Ativo',
  FINISHED: 'Concluído',
  CANCELED: 'Cancelado',
}

export const DIRECTION_LABELS: Record<EntryDirection, string> = {
  OUT: 'A pagar',
  IN: 'A receber',
}

/** Etiqueta da situação; quitado é "Pago" a pagar e "Recebido" a receber (architecture.md §4.4). */
export function statusLabel(status: EntryStatus, direction: EntryDirection): string {
  switch (status) {
    case 'PENDING': return 'Pendente'
    case 'PARTIALLY_PAID': return 'Parcial'
    case 'OVERDUE': return 'Atrasado'
    case 'PAID': return direction === 'OUT' ? 'Pago' : 'Recebido'
    case 'CANCELED': return 'Cancelado'
  }
}

/** Para onde o lançamento leva: a fatura do cartão vai para a página dela (o mês é o do vencimento, RN-92). */
export function entryPath(entry: Pick<ScheduledEntry, 'id' | 'sourceType' | 'creditCardId' | 'dueDate'>): string {
  return entry.sourceType === 'INVOICE' && entry.creditCardId
    ? `/cartoes/${entry.creditCardId}/faturas/${entry.dueDate.slice(0, 7)}`
    : `/previstos/${entry.id}`
}

/** Pode ser quitado, editado e cancelado. */
export function isOpen(status: EntryStatus): boolean {
  return status === 'PENDING' || status === 'PARTIALLY_PAID' || status === 'OVERDUE'
}

/** Situações do filtro, na ordem da tela, com o valor usado na URL (?situacao=). */
/** Até quando a lista "Em aberto" vai (§10.20): 7 ou 30 dias à frente, ou tudo ({@code null}). */
export type EntryPeriod = 7 | 30 | null

/** As opções de período, na ordem da tela; 30 dias é o padrão (sem nada na URL). */
export const PERIODS: { period: EntryPeriod; label: string; query: string }[] = [
  { period: 7, label: '7 dias', query: '7' },
  { period: 30, label: '30 dias', query: '' },
  { period: null, label: 'Tudo', query: 'tudo' },
]

/** O período da URL; sem ele, ou com um valor desconhecido, 30 dias. */
export function periodFromQuery(value: string | null): EntryPeriod {
  const option = PERIODS.find((candidate) => candidate.query !== '' && candidate.query === value)
  return option ? option.period : 30
}

export const SITUATIONS: { situation: EntrySituation; label: string; query: string }[] = [
  { situation: 'OPEN', label: 'Em aberto', query: '' },
  { situation: 'OVERDUE', label: 'Atrasados', query: 'atrasados' },
  { situation: 'PAID', label: 'Quitados', query: 'quitados' },
  { situation: 'CANCELED', label: 'Cancelados', query: 'cancelados' },
]

export function situationFromQuery(value: string | null): EntrySituation {
  return SITUATIONS.find((option) => option.query !== '' && option.query === value)?.situation ?? 'OPEN'
}

/** A direção vinda da URL (?direcao=IN abre "A receber"; o resto, "A pagar"). */
export function directionFromQuery(value: string | null): EntryDirection {
  return value === 'IN' ? 'IN' : 'OUT'
}

/** Pagar (a pagar) ou receber (a receber), para os textos dos botões. */
export const SETTLE_VERB: Record<EntryDirection, { selected: string; register: string; title: string; many: string }> = {
  OUT: {
    selected: 'Pagar selecionados', register: 'Registrar pagamento', title: 'Registrar pagamento',
    many: 'Pagamento de',
  },
  IN: {
    selected: 'Receber selecionados', register: 'Registrar recebimento', title: 'Registrar recebimento',
    many: 'Recebimento de',
  },
}
