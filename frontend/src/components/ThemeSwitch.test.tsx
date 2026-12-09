import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it } from 'vitest'
import { ThemeSwitch } from './ThemeSwitch'

afterEach(() => {
  localStorage.clear()
  delete document.documentElement.dataset.theme
})

describe('ThemeSwitch', () => {
  it('shows the stored choice and changes the theme on click', async () => {
    localStorage.setItem('gestor.tema', 'dark')
    render(<ThemeSwitch />)
    const user = userEvent.setup()

    const group = screen.getByRole('radiogroup', { name: 'Tema' })
    expect(group).toBeInTheDocument()
    expect(screen.getByRole('radio', { name: 'Escuro' })).toBeChecked()
    await user.click(screen.getByRole('radio', { name: 'Claro' }))

    expect(localStorage.getItem('gestor.tema')).toBe('light')
    expect(document.documentElement.dataset.theme).toBe('light')
    expect(screen.getByRole('radio', { name: 'Claro' })).toBeChecked()
  })

  it('keeps two switches in step (sidebar and "Mais")', async () => {
    render(<><ThemeSwitch /><ThemeSwitch /></>)
    const user = userEvent.setup()

    await user.click(screen.getAllByRole('radio', { name: 'Escuro' })[0])

    const dark = screen.getAllByRole('radio', { name: 'Escuro' })
    expect(dark[0]).toBeChecked()
    expect(dark[1]).toBeChecked()
  })

  it('starts on Sistema when nothing is stored', () => {
    render(<ThemeSwitch />)

    expect(screen.getByRole('radio', { name: 'Sistema' })).toBeChecked()
  })
})
