/** O calendário da agenda (RN-41): as semanas do mês, de domingo a sábado, e os nomes dos dias em português. */

const MONTHS = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro',
  'novembro', 'dezembro']
const WEEKDAYS = ['Domingo', 'Segunda', 'Terça', 'Quarta', 'Quinta', 'Sexta', 'Sábado']

/** As letras do cabeçalho, com o nome inteiro para leitores de tela. */
export const WEEKDAY_HEADERS = WEEKDAYS.map((name) => ({ letter: name[0], name }))

function parts(date: string): [number, number, number] {
  const [year, month, day] = date.split('-').map(Number)
  return [year, month, day ?? 1]
}

/** As semanas do mês ("aaaa-mm"): 7 posições cada, com a data (aaaa-mm-dd) ou nulo fora do mês. */
export function weeksOf(month: string): (string | null)[][] {
  const [year, monthNumber] = parts(month)
  const firstWeekday = new Date(Date.UTC(year, monthNumber - 1, 1)).getUTCDay()
  const days = new Date(Date.UTC(year, monthNumber, 0)).getUTCDate()
  const cells: (string | null)[] = Array.from({ length: firstWeekday }, () => null)
  for (let day = 1; day <= days; day++) cells.push(`${month}-${String(day).padStart(2, '0')}`)
  while (cells.length % 7 !== 0) cells.push(null)
  return Array.from({ length: cells.length / 7 }, (_, week) => cells.slice(week * 7, week * 7 + 7))
}

/** "Sexta, 15 de janeiro". */
export function dayTitle(date: string): string {
  const [year, month, day] = parts(date)
  const weekday = new Date(Date.UTC(year, month - 1, day)).getUTCDay()
  return `${WEEKDAYS[weekday]}, ${day} de ${MONTHS[month - 1]}`
}

/** "15 de janeiro". */
export function dayAndMonth(date: string): string {
  const [, month, day] = parts(date)
  return `${day} de ${MONTHS[month - 1]}`
}
