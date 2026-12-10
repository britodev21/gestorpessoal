import { ApiError } from '../services/types'

export interface FormError {
  title: string
  detail?: string
  /** Recurso do plano Pro no Grátis (402): o alerta leva para os planos (§10.16). */
  upgrade?: boolean
}

/** Mensagem para o topo do formulário a partir de qualquer erro. */
export function toFormError(error: unknown): FormError {
  if (error instanceof ApiError) {
    return { title: error.title, detail: error.detail, ...(error.status === 402 ? { upgrade: true } : {}) }
  }
  return { title: 'Não foi possível conectar', detail: 'Verifique sua internet e tente novamente.' }
}

export function fieldErrorsOf(error: unknown): Record<string, string> {
  return error instanceof ApiError && error.errors ? error.errors : {}
}
