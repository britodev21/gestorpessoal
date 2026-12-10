/** Sai do app para outro site (o pagamento no Mercado Pago, §10.16). Separado para os testes trocarem. */
export function redirectTo(url: string): void {
  window.location.assign(url)
}
