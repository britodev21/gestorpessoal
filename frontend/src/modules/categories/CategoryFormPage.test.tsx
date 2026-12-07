import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { callsTo, delayed, json } from '../../test/fakeApi'
import { bodyOf, renderApp } from '../../test/renderApp'
import { moradia } from './categoryFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('CategoryFormPage', () => {
  it('creates a category with the chosen color and icon', async () => {
    const fetchMock = renderApp('/categorias/nova', (path, init) => {
      if (path === '/categories' && init?.method === 'POST') {
        return json(201, { id: 'c9', name: 'Pets', type: 'EXPENSE', color: '#C2416B', icon: 'dog', active: true })
      }
      if (path === '/categories') return json(200, [])
      return undefined
    })
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Nome'), 'Pets')
    await user.click(screen.getByRole('radio', { name: '#C2416B' }))
    await user.click(screen.getByRole('radio', { name: 'Pet' }))
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByRole('heading', { name: 'Categorias' })).toBeInTheDocument()
    const post = fetchMock.mock.calls.find(([input, init]) =>
      String(input) === '/api/v1/categories' && init?.method === 'POST')
    expect(bodyOf(post?.[1])).toEqual({ name: 'Pets', type: 'EXPENSE', color: '#C2416B', icon: 'dog' })
  })

  it('preselects the type from the query string', async () => {
    renderApp('/categorias/nova?tipo=INCOME')

    expect(await screen.findByLabelText('Tipo')).toHaveValue('INCOME')
    expect(screen.getByRole('radio', { name: 'Etiqueta' })).toBeChecked()
  })

  it("shows the server's name error under the field", async () => {
    renderApp('/categorias/nova', (path, init) => {
      if (path === '/categories' && init?.method === 'POST') {
        return json(409, {
          title: 'Nome já usado', detail: 'Já existe uma categoria de despesa com esse nome.',
          errors: { name: 'Já existe uma categoria de despesa com esse nome.' },
        })
      }
      return undefined
    })
    const user = userEvent.setup()

    await user.type(await screen.findByLabelText('Nome'), 'Moradia')
    await user.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByText('Já existe uma categoria de despesa com esse nome.')).toBeInTheDocument()
    expect(screen.getByLabelText('Nome')).toHaveAttribute('aria-invalid', 'true')
  })

  it('deletes after confirmation', async () => {
    const fetchMock = renderApp('/categorias/c1', (path, init) => {
      if (path === '/categories/c1' && init?.method === 'DELETE') return new Response(null, { status: 204 })
      if (path === '/categories/c1') return json(200, moradia)
      if (path === '/categories') return json(200, [])
      return undefined
    })
    const user = userEvent.setup()

    expect(await screen.findByLabelText('Nome')).toHaveValue('Moradia')
    expect(screen.getByRole('radio', { name: 'Casa' })).toBeChecked()
    await user.click(screen.getByRole('button', { name: 'Excluir' }))
    expect(screen.getByText('Excluir a categoria Moradia? Essa ação não pode ser desfeita.')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Excluir definitivamente' }))

    expect(await screen.findByRole('heading', { name: 'Categorias' })).toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([input, init]) =>
      String(input) === '/api/v1/categories/c1' && init?.method === 'DELETE')).toBe(true)
  })

  it('sends a single reactivation on double click', async () => {
    const archived = { ...moradia, active: false }
    const fetchMock = renderApp('/categorias/c1', (path, init) => {
      if (path === '/categories/c1/reactivate' && init?.method === 'POST') return delayed(json(200, moradia))
      if (path === '/categories/c1') return json(200, archived)
      return undefined
    })
    const user = userEvent.setup()

    await user.dblClick(await screen.findByRole('button', { name: 'Reativar' }))

    await waitFor(() => expect(screen.getByLabelText('Nome')).toBeEnabled())
    expect(callsTo(fetchMock, '/categories/c1/reactivate')).toHaveLength(1)
  })
})
