/**
 * Aviso de "lançamento novo salvo" (§10.18): o formulário avisa e o layout faz a bolinha do "+" decolar.
 * Um evento da janela, e não estado do React, porque o formulário sai da tela logo depois de salvar.
 */
export const LAUNCH_EVENT = 'gestor:lancamento'

/** Ponto, na tela, de onde a bolinha sai quando o "+" do celular não está à vista (o botão Salvar no desktop). */
export interface LaunchOrigin {
  x: number
  y: number
}

/** Avisa que um lançamento novo foi salvo; {@code from} é o elemento de onde a bolinha sai no desktop. */
export function announceLaunch(from?: Element | null): void {
  const rect = from?.getBoundingClientRect()
  const detail: LaunchOrigin | null = rect ? { x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 } : null
  window.dispatchEvent(new CustomEvent<LaunchOrigin | null>(LAUNCH_EVENT, { detail }))
}
