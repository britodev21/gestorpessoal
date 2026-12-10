import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { carteira, nubank } from '../accounts/accountFixtures'
import { moradia, salario } from '../categories/categoryFixtures'
import { entryPageOf } from '../schedule/scheduleFixtures'
import type { ImportBatch } from '../../services/types'
import { json, type Handler } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { marketRow, readyBatch } from './importFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

function api(batch: ImportBatch = readyBatch, extra: Handler = () => undefined): Handler {
  return (path, init) => {
    const response = extra(path, init)
    if (response) return response
    if (path === '/imports/b1') return json(200, batch)
    if (path === '/accounts') return json(200, [nubank, carteira])
    if (path === '/categories') return json(200, [moradia, salario])
    if (path.startsWith('/scheduled-entries?')) return json(200, entryPageOf([]))
    return undefined
  }
}

function callsTo(fetchMock: ReturnType<typeof renderApp>, ending: string) {
  return fetchMock.mock.calls.filter(([url]) => String(url).endsWith(ending))
}

const rowOf = async (description: string) => {
  const item = (await screen.findByText(description)).closest('li')
  if (!item) throw new Error(`linha ${description} não encontrada`)
  return item
}

describe('ImportReviewPage (passo 3)', () => {
  it('sums up the rows and filters them by situation', async () => {
    renderApp('/movimentacoes/importar/b1', api())
    const user = userEvent.setup()

    const filter = await screen.findByRole('radiogroup', { name: 'Mostrar' })
    expect(within(filter).getAllByRole('radio').map((radio) => radio.closest('label')?.textContent)).toEqual([
      'Todas5', 'Para importar2', 'Ignoradas1', 'Já importadas1', 'Com erro1',
    ])
    expect(within(await rowOf('Padaria')).getByText('Possível duplicata')).toBeInTheDocument()
    expect(within(await rowOf('Café')).getByText('Já importada')).toBeInTheDocument()

    await user.click(within(filter).getByRole('radio', { name: /Com erro/ }))

    expect(screen.queryByText('Mercado Bom Preço')).not.toBeInTheDocument()
    expect(screen.getByText('Data inválida: "32/12/2026".')).toBeInTheDocument()
  })

  it('changing the type asks for what the new type needs', async () => {
    const transfer = { ...readyBatch, rows: [{ ...marketRow, rowType: 'TRANSFER' as const, categoryId: null }] }
    const fetchMock = renderApp('/movimentacoes/importar/b1', api(readyBatch, (path, init) =>
      path === '/imports/b1/rows/r1' && init?.method === 'PATCH' ? json(200, transfer) : undefined))
    const user = userEvent.setup()

    const row = await rowOf('Mercado Bom Preço')
    await user.selectOptions(within(row).getByRole('combobox', { name: 'Tipo' }), 'TRANSFER')

    expect(bodyOf(callsTo(fetchMock, '/imports/b1/rows/r1')[0][1])).toEqual({
      rowType: 'TRANSFER', categoryId: null, counterpartAccountId: null, scheduledEntryId: null,
    })
    const updated = await rowOf('Mercado Bom Preço')
    expect(within(updated).getByRole('combobox', { name: 'Outra conta' })).toBeInTheDocument()
    expect(within(updated).getByText('Falta escolher a outra conta.')).toBeInTheDocument()
  })

  it('ignores a row', async () => {
    const fetchMock = renderApp('/movimentacoes/importar/b1', api(readyBatch, (path, init) =>
      path === '/imports/b1/rows/r1' && init?.method === 'PATCH'
        ? json(200, { ...readyBatch, rows: [{ ...marketRow, status: 'IGNORED' }] }) : undefined))
    const user = userEvent.setup()

    await user.click(within(await rowOf('Mercado Bom Preço')).getByRole('checkbox', { name: 'Ignorar' }))

    expect(bodyOf(callsTo(fetchMock, '/imports/b1/rows/r1')[0][1])).toEqual({ ignored: true })
  })

  it('renames a row', async () => {
    const fetchMock = renderApp('/movimentacoes/importar/b1', api(readyBatch, (path, init) =>
      path === '/imports/b1/rows/r1' && init?.method === 'PATCH'
        ? json(200, { ...readyBatch, rows: [{ ...marketRow, description: 'Feira do mês' }] }) : undefined))
    const user = userEvent.setup()

    await user.click(within(await rowOf('Mercado Bom Preço')).getByRole('button', { name: 'Editar descrição' }))
    const field = screen.getByRole('textbox', { name: 'Descrição' })
    expect(field).toHaveValue('Mercado Bom Preço')
    await user.clear(field)
    await user.type(field, 'Feira do mês{Enter}')

    expect(bodyOf(callsTo(fetchMock, '/imports/b1/rows/r1')[0][1])).toEqual({ description: 'Feira do mês' })
    expect(await screen.findByText('Feira do mês')).toBeInTheDocument()
    expect(screen.queryByRole('textbox', { name: 'Descrição' })).not.toBeInTheDocument()
  })

  it('cancels renaming with Esc', async () => {
    const fetchMock = renderApp('/movimentacoes/importar/b1', api())
    const user = userEvent.setup()

    await user.click(within(await rowOf('Mercado Bom Preço')).getByRole('button', { name: 'Editar descrição' }))
    await user.type(screen.getByRole('textbox', { name: 'Descrição' }), ' xyz{Escape}')

    expect(screen.queryByRole('textbox', { name: 'Descrição' })).not.toBeInTheDocument()
    expect(screen.getByText('Mercado Bom Preço')).toBeInTheDocument()
    expect(callsTo(fetchMock, '/imports/b1/rows/r1')).toHaveLength(0)
  })

  it('uses the category on the rows with the same description', async () => {
    const twin = { ...marketRow, id: 'r9', rowNumber: 9, description: 'MERCADO  bom preço', categoryId: 'c2' }
    const batch = { ...readyBatch, rows: [marketRow, twin] }
    const fetchMock = renderApp('/movimentacoes/importar/b1', api(batch, (path, init) =>
      path.startsWith('/imports/b1/rows/') && init?.method === 'PATCH'
        ? json(200, { ...batch, rows: [{ ...marketRow, categoryId: 'c9' }, twin] }) : undefined))
    const user = userEvent.setup()

    await user.click(within(await rowOf('Mercado Bom Preço')).getByRole('button', { name: 'Usar em mais 1 linha igual' }))

    expect(bodyOf(callsTo(fetchMock, '/imports/b1/rows/r1')[0][1])).toEqual({
      rowType: 'EXPENSE', categoryId: 'c1', counterpartAccountId: null, scheduledEntryId: null, applyToSimilar: true,
    })
  })

  it('confirms and shows the receipt', async () => {
    const confirmed: ImportBatch = { ...readyBatch, status: 'CONFIRMED', importedRows: 2, validRows: 0,
      confirmedAt: '2026-12-10T15:05:00Z',
      rows: readyBatch.rows.map((row) => (row.status === 'VALID' ? { ...row, status: 'IMPORTED', transactionId: 't1' } : row)) }
    renderApp('/movimentacoes/importar/b1', api(readyBatch, (path, init) =>
      path === '/imports/b1/confirm' && init?.method === 'POST' ? json(200, confirmed) : undefined))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Importar 2 movimentações' }))

    expect(await screen.findByText('Importação concluída')).toBeInTheDocument()
    expect(screen.getByText('2 movimentações importadas de extrato dezembro.csv.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver movimentações' })).toHaveAttribute('href', '/movimentacoes')
    expect(screen.queryByRole('button', { name: /Importar/ })).not.toBeInTheDocument()
  })

  it('shows on each row why the confirmation was refused', async () => {
    renderApp('/movimentacoes/importar/b1', api(readyBatch, (path, init) =>
      path === '/imports/b1/confirm' && init?.method === 'POST' ? json(400, {
        title: 'Dados inválidos', detail: 'Verifique os campos destacados.', errors: { 'rows[2]': 'Escolha a categoria.' },
      }) : undefined))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Importar 2 movimentações' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Algumas linhas precisam de ajuste')
    expect(within(await rowOf('Mercado Bom Preço')).getByText('Escolha a categoria.')).toBeInTheDocument()
  })

  it('sends to the columns step when the batch was not mapped yet', async () => {
    renderApp('/movimentacoes/importar/b1', api({ ...readyBatch, status: 'PROCESSING', rows: [] }))

    expect(await screen.findByRole('link', { name: 'Escolher as colunas' }))
      .toHaveAttribute('href', '/movimentacoes/importar/b1/colunas')
  })
})
