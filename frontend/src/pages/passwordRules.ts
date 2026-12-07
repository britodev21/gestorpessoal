/** Mesmas regras do backend: mínimo de 8 caracteres e máximo de 72 bytes em UTF-8. */
export function passwordError(password: string): string | undefined {
  if ([...password].length < 8) return 'Use pelo menos 8 caracteres.'
  if (new TextEncoder().encode(password).length > 72) return 'A senha é longa demais.'
  return undefined
}

export function confirmationError(password: string, confirmation: string): string | undefined {
  return password === confirmation ? undefined : 'As senhas não conferem.'
}
