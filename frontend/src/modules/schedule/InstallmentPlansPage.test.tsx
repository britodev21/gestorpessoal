import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { json, type Handler } from '../../test/fakeApi'
import { renderApp } from '../../test/renderApp'
import type { InstallmentPlan } from '../../services/types'
import { moradia, salario } from '../categories/categoryFixtures'
import { cursoCancelado, geladeira, sofaConcluido } from './installmentFixtures'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

function api(plans: InstallmentPlan[]): Handler {
  return (path) => {
    if (path === '/installment-plans') return json(200, plans)
    if (path === '/categories') return json(200, [moradia, salario])
    return undefined
  }
}

describe('InstallmentPlansPage', () => {
  it('lista com o progresso, o próximo vencimento e a situação', async () => {
    renderApp('/previstos/parcelamentos', api([geladeira, cursoCancelado, sofaConcluido]))

    const list = await screen.findByRole('list', { name: 'Parcelamentos' })
    const fridge = within(list).getByRole('link', { name: /Geladeira/ })
    expect(fridge).toHaveAttribute('href', '/previstos/parcelamentos/p1')
    expect(fridge).toHaveTextContent('1 de 3 quitadas')
    expect(fridge).toHaveTextContent('Próximo vencimento 05/03/2027')
    expect(fridge).toHaveTextContent(/R\$\s1\.000,00/)
    expect(fridge).toHaveTextContent('Ativo')
    expect(within(list).getByRole('link', { name: /Curso/ })).toHaveTextContent('Cancelado')
    expect(within(list).getByRole('link', { name: /Sofá/ })).toHaveTextContent('Concluído')

    const nav = screen.getByRole('navigation', { name: 'Seções de A pagar e receber' })
    expect(within(nav).getByRole('link', { name: 'Parcelamentos' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('link', { name: 'Novo parcelamento' })).toHaveAttribute('href', '/previstos/parcelamentos/novo')
  })

  it('lista vazia explica para que serve', async () => {
    renderApp('/previstos/parcelamentos', api([]))

    expect(await screen.findByText('Nenhum parcelamento ainda.')).toBeInTheDocument()
  })
})
