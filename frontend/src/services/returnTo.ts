/**
 * O destino de {@code ?voltar=} depois de entrar ou criar a conta: só caminhos do próprio app ("/..."), nunca
 * outro site ("//outro.com" ou "/\outro.com").
 */
export function returnTarget(search: URLSearchParams): string {
  const target = search.get('voltar')
  if (!target || !target.startsWith('/') || target.startsWith('//') || target.startsWith('/\\')) return '/'
  return target
}

/** "?voltar=..." para levar o destino adiante (do login para o cadastro e vice-versa). */
export function returnQuery(target: string): string {
  return target === '/' ? '' : `?voltar=${encodeURIComponent(target)}`
}
