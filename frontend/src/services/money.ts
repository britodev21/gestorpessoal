/** Valores monetários chegam e saem da API como string decimal ("1234.56"); nunca como float. */

const MAX_INTEGER_DIGITS = 13

const currency = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })
const plain = new Intl.NumberFormat('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/** "1234.5" → "R$ 1.234,50". */
export function formatMoney(value: string): string {
  return currency.format(Number(value))
}

/** "1234.5" → "1.234,50": o valor no formato em que a pessoa digita. */
export function formatMoneyInput(value: string): string {
  return plain.format(Number(value))
}

/**
 * Lê um valor digitado no formato brasileiro e devolve a string decimal da API, ou null se for
 * inválido. Ponto separa milhares e vírgula separa centavos; "10.5" (ponto com 1 ou 2 casas) também
 * vale como decimal. Aceita "R$" e sinal negativo.
 */
export function parseMoneyInput(text: string): string | null {
  let value = text.trim()
  let negative = false
  if (value.startsWith('-')) {
    negative = true
    value = value.slice(1).trim()
  }
  value = value.replace(/^R\$\s*/, '')

  const match = /^(\d{1,3}(?:\.\d{3})+)(?:,(\d{1,2}))?$/.exec(value)
    ?? /^(\d+)(?:,(\d{1,2}))?$/.exec(value)
    ?? /^(\d+)\.(\d{1,2})$/.exec(value)
  if (!match) {
    return null
  }
  const integer = match[1].replaceAll('.', '').replace(/^0+(?=\d)/, '')
  if (integer.length > MAX_INTEGER_DIGITS) {
    return null
  }
  const result = `${integer}.${(match[2] ?? '').padEnd(2, '0')}`
  return negative && result !== '0.00' ? `-${result}` : result
}

/**
 * Aplica a opção "Saldo negativo" a um valor lido por {@link parseMoneyInput}, porque o teclado numérico do
 * celular não tem sinal de menos. Um valor digitado com "-" continua negativo; zero continua zero.
 */
export function withSign(amount: string, negative: boolean): string {
  if (!negative || amount.startsWith('-') || amount === '0.00') return amount
  return `-${amount}`
}

/** "12.34" → 1234n: string decimal da API em centavos inteiros. */
export function toCents(value: string): bigint {
  const negative = value.startsWith('-')
  const [integer, fraction = ''] = value.replace('-', '').split('.')
  const cents = BigInt(integer) * 100n + BigInt(fraction.padEnd(2, '0').slice(0, 2))
  return negative ? -cents : cents
}

/** 1234n → "12.34": centavos inteiros na string decimal da API. */
export function fromCents(total: bigint): string {
  const absolute = total < 0n ? -total : total
  const cents = (absolute % 100n).toString().padStart(2, '0')
  return `${total < 0n ? '-' : ''}${absolute / 100n}.${cents}`
}

/** Soma strings decimais em centavos inteiros. */
export function sumMoney(values: string[]): string {
  return fromCents(values.reduce((sum, value) => sum + toCents(value), 0n))
}
