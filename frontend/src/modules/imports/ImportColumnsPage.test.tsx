import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, type Handler } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { readyBatch, uploadedBatch, uploadedCardBatch } from './importFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

function api(map: () => Response = () => json(200, readyBatch), batch = uploadedBatch): Handler {
  return (path) => {
    if (path === '/imports/b1/mapping') return map()
    if (path === '/imports/b1') return json(200, batch)
    return undefined
  }
}

/** O que a prévia diz que cada linha vai virar, na ordem das linhas. */
function previewKinds() {
  const preview = screen.getByRole('table', { name: 'Primeiras linhas do arquivo' })
  return within(preview).getAllByRole('row').slice(1).map((row) => row.firstElementChild?.textContent)
}

function mappingCall(fetchMock: ReturnType<typeof renderApp>) {
  return fetchMock.mock.calls.find(([url]) => String(url).endsWith('/imports/b1/mapping'))
}

describe('ImportColumnsPage (passo 2)', () => {
  it('shows the first lines and preselects the suggested columns', async () => {
    renderApp('/movimentacoes/importar/b1/colunas', api())

    expect(await screen.findByRole('heading', { name: 'Escolha as colunas' })).toBeInTheDocument()
    const preview = await screen.findByRole('table', { name: 'Primeiras linhas do arquivo' })
    expect(within(preview).getAllByRole('columnheader').map((cell) => cell.textContent))
      .toEqual(['Entra como', 'Data', 'Histórico', 'Valor'])
    expect(within(preview).getAllByRole('row')).toHaveLength(4)
    expect(previewKinds()).toEqual(['Despesa', 'Receita', 'Receita'])
    expect(screen.getByRole('radio', { name: /Gasto com sinal de menos/ })).toBeChecked()
    expect(screen.getByRole('combobox', { name: 'Data' })).toHaveValue('0')
    expect(screen.getByRole('combobox', { name: 'Descrição' })).toHaveValue('1')
    expect(screen.getByRole('combobox', { name: 'Valor' })).toHaveValue('2')
    expect(screen.getByRole('radio', { name: 'Uma coluna com sinal' })).toBeChecked()
  })

  it('sends the mapping and opens the review', async () => {
    const fetchMock = renderApp('/movimentacoes/importar/b1/colunas', api())
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Continuar' }))

    expect(await screen.findByRole('heading', { name: 'Revise as linhas' })).toBeInTheDocument()
    expect(bodyOf(mappingCall(fetchMock)?.[1])).toEqual({
      hasHeader: true, dateColumn: 0, descriptionColumn: 1, amountColumn: 2, debitColumn: null, creditColumn: null,
      positiveIsOut: false,
    })
  })

  it('reads a card statement, where purchases come positive, and shows how each line will enter', async () => {
    const fetchMock = renderApp('/movimentacoes/importar/b1/colunas', api(undefined, uploadedCardBatch))
    const user = userEvent.setup()

    expect(await screen.findByRole('radio', { name: /Gasto positivo/ })).toBeChecked()
    expect(previewKinds()).toEqual(['Despesa', 'Receita', 'Receita'])
    expect(screen.getByText(/Na prévia: 1 despesa e 2 receitas\./)).toBeInTheDocument()
    await user.click(screen.getByRole('radio', { name: /Gasto com sinal de menos/ }))
    expect(previewKinds()).toEqual(['Receita', 'Despesa', 'Despesa'])
    expect(screen.getByText(/Na prévia: 2 despesas e 1 receita\./)).toBeInTheDocument()
    await user.click(screen.getByRole('radio', { name: /Gasto positivo/ }))
    await user.click(screen.getByRole('button', { name: 'Continuar' }))

    expect(bodyOf(mappingCall(fetchMock)?.[1])).toMatchObject({ amountColumn: 2, positiveIsOut: true })
  })

  it('can read debit and credit from separate columns', async () => {
    const fetchMock = renderApp('/movimentacoes/importar/b1/colunas', api())
    const user = userEvent.setup()

    await user.click(await screen.findByRole('radio', { name: 'Débito e crédito em colunas separadas' }))
    await user.selectOptions(screen.getByRole('combobox', { name: 'Débito' }), '2')
    await user.selectOptions(screen.getByRole('combobox', { name: 'Crédito' }), '1')
    await user.click(screen.getByRole('button', { name: 'Continuar' }))

    expect(bodyOf(mappingCall(fetchMock)?.[1])).toEqual({
      hasHeader: true, dateColumn: 0, descriptionColumn: 1, amountColumn: null, debitColumn: 2, creditColumn: 1,
      positiveIsOut: false,
    })
    expect(screen.queryByRole('radio', { name: /Gasto positivo/ })).not.toBeInTheDocument()
  })

  it('names the columns by number when the first line is data', async () => {
    renderApp('/movimentacoes/importar/b1/colunas', api())
    const user = userEvent.setup()

    await user.click(await screen.findByRole('checkbox', { name: 'A primeira linha é o cabeçalho' }))

    const preview = screen.getByRole('table', { name: 'Primeiras linhas do arquivo' })
    expect(within(preview).getAllByRole('columnheader').map((cell) => cell.textContent))
      .toEqual(['Entra como', 'Coluna 1', 'Coluna 2', 'Coluna 3'])
    expect(within(preview).getAllByRole('row')).toHaveLength(5)
    expect(within(screen.getByRole('combobox', { name: 'Data' })).getAllByRole('option').map((o) => o.textContent))
      .toEqual(['Escolha a coluna', 'Coluna 1', 'Coluna 2', 'Coluna 3'])
  })

  it('shows the mapping errors under each choice', async () => {
    renderApp('/movimentacoes/importar/b1/colunas', api(() => json(400, {
      title: 'Dados inválidos', detail: 'Verifique os campos destacados.',
      errors: { descriptionColumn: 'Use colunas diferentes para data, descrição e valor.' },
    })))
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Continuar' }))

    expect(await screen.findByText('Use colunas diferentes para data, descrição e valor.')).toBeInTheDocument()
  })
})
