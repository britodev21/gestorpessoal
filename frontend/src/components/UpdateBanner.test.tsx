import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { markUpdateReady, resetPwaState } from '../services/pwa'
import { UpdateBanner } from './UpdateBanner'

afterEach(() => {
  act(() => resetPwaState())
})

describe('UpdateBanner', () => {
  it('stays hidden while there is no new version', () => {
    const { container } = render(<UpdateBanner />)

    expect(container).toBeEmptyDOMElement()
  })

  it('offers the new version and updates on request', async () => {
    const apply = vi.fn(async () => undefined)
    render(<UpdateBanner />)

    act(() => markUpdateReady(apply))
    expect(screen.getByRole('status')).toHaveTextContent('Versão nova do app disponível.')
    await userEvent.setup().click(screen.getByRole('button', { name: 'Atualizar' }))

    expect(apply).toHaveBeenCalledTimes(1)
  })
})
