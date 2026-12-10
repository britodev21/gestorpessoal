import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import { readyBatch, uploadedBatch } from './importFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('ImportsPage (importações anteriores)', () => {
  it('lists the batches with where each one stopped', async () => {
    renderApp('/movimentacoes/importacoes', (path) => (path === '/imports' ? json(200, [
      { ...readyBatch, id: 'b3', fileName: 'novembro.csv', status: 'CONFIRMED', importedRows: 38 },
      { ...readyBatch, id: 'b2', fileName: 'dezembro.csv' },
      { ...uploadedBatch, id: 'b1', fileName: 'outubro.xlsx' },
      { ...uploadedBatch, id: 'b0', fileName: 'errado.csv', status: 'CANCELED' },
    ]) : undefined))

    const list = await screen.findByRole('list', { name: 'Importações' })
    const items = within(list).getAllByRole('listitem')
    expect(items[0]).toHaveTextContent('novembro.csv')
    expect(items[0]).toHaveTextContent('Importada · 38 movimentações')
    expect(within(items[0]).getByRole('link')).toHaveAttribute('href', '/movimentacoes/importar/b3')
    expect(items[1]).toHaveTextContent('Em revisão')
    expect(within(items[1]).getByRole('link')).toHaveAttribute('href', '/movimentacoes/importar/b2')
    expect(items[2]).toHaveTextContent('Falta escolher as colunas')
    expect(within(items[2]).getByRole('link')).toHaveAttribute('href', '/movimentacoes/importar/b1/colunas')
    expect(items[3]).toHaveTextContent('Cancelada')
    expect(within(items[3]).queryByRole('link')).not.toBeInTheDocument()
  })

  it('invites to import when there is nothing yet', async () => {
    renderApp('/movimentacoes/importacoes', (path) => (path === '/imports' ? json(200, []) : undefined))

    expect(await screen.findByRole('link', { name: 'Importar extrato' })).toHaveAttribute('href', '/movimentacoes/importar')
  })
})
