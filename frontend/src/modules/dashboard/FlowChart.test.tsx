import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { dashboard } from './dashboardFixtures'
import { FlowChart } from './FlowChart'

describe('FlowChart', () => {
  it('draws one group per month with short labels and a legend', () => {
    const { container } = render(<FlowChart flow={dashboard.monthlyFlow} />)

    const labels = [...container.querySelectorAll('svg text[data-axis]')].map((node) => node.textContent)
    expect(labels).toEqual(['ago', 'set', 'out', 'nov', 'dez', 'jan'])
    expect(container.querySelectorAll('svg [data-series="income"]')).toHaveLength(6)
    expect(container.querySelectorAll('svg [data-series="expense"]')).toHaveLength(6)
    expect(screen.getByText('Receitas', { selector: 'figcaption span' })).toBeInTheDocument()
    expect(screen.getByText('Despesas', { selector: 'figcaption span' })).toBeInTheDocument()
  })

  it('highlights the current month and shows its result in a bubble', () => {
    const { container } = render(<FlowChart flow={dashboard.monthlyFlow} />)

    expect(container.querySelectorAll('svg [data-current="true"]')).toHaveLength(2)
    expect(container.querySelectorAll('svg [data-past="true"]')).toHaveLength(10)
    expect(container.querySelector('svg [data-bubble]')).toHaveTextContent(/^\+R\$\s4\.420$/)
  })

  it('shows a negative result with a minus sign', () => {
    const flow = [{ month: '2027-01', income: '100.00', expense: '350.40' }]
    const { container } = render(<FlowChart flow={flow} />)

    expect(container.querySelector('svg [data-bubble]')).toHaveTextContent(/^−R\$\s250$/)
  })

  it('has a table with the same numbers for screen readers', () => {
    render(<FlowChart flow={dashboard.monthlyFlow} />)

    const table = screen.getByRole('table', { name: 'Fluxo dos últimos 6 meses' })
    const january = within(table).getByRole('row', { name: /janeiro de 2027/ })
    expect(january).toHaveTextContent(/R\$\s5\.000,00/)
    expect(january).toHaveTextContent(/R\$\s580,00/)
  })

  it('tells each bar value on hover', () => {
    const { container } = render(<FlowChart flow={dashboard.monthlyFlow} />)

    const titles = [...container.querySelectorAll('svg title')].map((node) => node.textContent)
    expect(titles).toContain('janeiro de 2027 · Despesas R$ 580,00'.replace(' R$ ', ' R$ '))
  })
})
