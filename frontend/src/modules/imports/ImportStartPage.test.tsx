import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { bancoAntigo, carteira, nubank } from '../accounts/accountFixtures'
import { nubankCardAccount } from '../cards/cardFixtures'
import { json, type Handler } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import { uploadedBatch } from './importFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

function api(upload: () => Response = () => json(201, uploadedBatch)): Handler {
  return (path, init) => {
    if (path === '/accounts') return json(200, [nubank, carteira, bancoAntigo, nubankCardAccount])
    if (path === '/imports' && init?.method === 'POST') return upload()
    if (path === '/imports/b1') return json(200, uploadedBatch)
    return undefined
  }
}

const file = () => new File(['Data;Histórico;Valor\n08/12/2026;Mercado;-10,00\n'], 'extrato.csv', { type: 'text/csv' })

describe('ImportStartPage (passo 1)', () => {
  it('offers only active accounts that are not cards', async () => {
    renderApp('/movimentacoes/importar', api())

    const account = await screen.findByRole('combobox', { name: 'Conta do extrato' })
    const names = [...(account as HTMLSelectElement).options].map((option) => option.textContent)
    expect(names).toEqual(['Escolha a conta', 'Carteira', 'Nubank'])
    expect(screen.getByRole('link', { name: 'Importações anteriores' })).toHaveAttribute('href', '/movimentacoes/importacoes')
  })

  it('sends the file with the account and opens the columns step', async () => {
    const fetchMock = renderApp('/movimentacoes/importar', api())
    const user = userEvent.setup()

    await user.selectOptions(await screen.findByRole('combobox', { name: 'Conta do extrato' }), 'a1')
    await user.upload(screen.getByLabelText('Arquivo do extrato'), file())
    await user.click(screen.getByRole('button', { name: 'Enviar' }))

    expect(await screen.findByRole('heading', { name: 'Escolha as colunas' })).toBeInTheDocument()
    const call = fetchMock.mock.calls.find(([url, init]) => String(url).endsWith('/imports') && init?.method === 'POST')
    const body = call?.[1]?.body as FormData
    expect(body.get('accountId')).toBe('a1')
    expect((body.get('file') as File).name).toBe('extrato.csv')
  })

  it('asks for the account and the file before sending', async () => {
    const fetchMock = renderApp('/movimentacoes/importar', api())
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Enviar' }))

    expect(screen.getByText('Escolha a conta do extrato.')).toBeInTheDocument()
    expect(screen.getByText('Escolha o arquivo do extrato.')).toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([url, init]) => String(url).endsWith('/imports') && init?.method === 'POST'))
      .toBe(false)
  })

  it('shows what the server says about the file', async () => {
    renderApp('/movimentacoes/importar', api(() => json(400, {
      title: 'Dados inválidos', detail: 'Verifique os campos destacados.', errors: { file: 'Envie o extrato em CSV ou XLSX.' },
    })))
    const user = userEvent.setup()

    await user.selectOptions(await screen.findByRole('combobox', { name: 'Conta do extrato' }), 'a1')
    await user.upload(screen.getByLabelText('Arquivo do extrato'), file())
    await user.click(screen.getByRole('button', { name: 'Enviar' }))

    expect(await screen.findByText('Envie o extrato em CSV ou XLSX.')).toBeInTheDocument()
  })

  it('tells when the same file was already sent', async () => {
    renderApp('/movimentacoes/importar', api(() => json(409, {
      title: 'Arquivo já enviado', detail: 'Este arquivo já foi enviado para esta conta.',
    })))
    const user = userEvent.setup()

    await user.selectOptions(await screen.findByRole('combobox', { name: 'Conta do extrato' }), 'a1')
    await user.upload(screen.getByLabelText('Arquivo do extrato'), file())
    await user.click(screen.getByRole('button', { name: 'Enviar' }))

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Arquivo já enviado'))
  })
})
