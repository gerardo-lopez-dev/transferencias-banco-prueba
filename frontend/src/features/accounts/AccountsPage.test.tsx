import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { problem, url } from '../../test/handlers'
import { renderWithProviders } from '../../test/renderWithProviders'
import { server } from '../../test/server'
import { AccountsPage } from './AccountsPage'

const pyg = { id: 'a1', maskedNumber: '****1234', currency: 'PYG', balance: '15000000', status: 'ACTIVE' }
const usd = { id: 'a2', maskedNumber: '****5678', currency: 'USD', balance: '2500.00', status: 'ACTIVE' }

// Intl uses non-breaking spaces between the code and the digits.
const text = (el: HTMLElement) => (el.textContent ?? '').replace(/ /g, ' ')

describe('AccountsPage', () => {
  it('shows a card per account with masked number and formatted balance', async () => {
    server.use(http.get(url('/api/v1/accounts'), () => HttpResponse.json([pyg, usd])))
    renderWithProviders(<AccountsPage />)

    const cards = await screen.findAllByTestId('account-card')
    expect(cards).toHaveLength(2)
    expect(text(cards[0]!)).toContain('****1234')
    expect(text(cards[0]!)).toContain('PYG 15.000.000')
    expect(text(cards[1]!)).toContain('****5678')
    expect(text(cards[1]!)).toContain('USD 2.500,00')
    expect(screen.getAllByText('Saldo disponible')).toHaveLength(2)
  })

  it('shows skeletons while loading', () => {
    server.use(http.get(url('/api/v1/accounts'), () => new Promise<never>(() => {})))
    renderWithProviders(<AccountsPage />)
    expect(screen.getAllByTestId('account-skeleton')).toHaveLength(2)
  })

  it('marks an inactive account', async () => {
    server.use(
      http.get(url('/api/v1/accounts'), () =>
        HttpResponse.json([{ ...pyg, balance: '0', status: 'INACTIVE' }]),
      ),
    )
    renderWithProviders(<AccountsPage />)
    expect(await screen.findByText('Inactiva')).toBeInTheDocument()
  })

  it('shows a message when there are no accounts', async () => {
    server.use(http.get(url('/api/v1/accounts'), () => HttpResponse.json([])))
    renderWithProviders(<AccountsPage />)
    expect(await screen.findByText('Todavía no tenés cuentas.')).toBeInTheDocument()
  })

  it('shows the error and the correlation id on a 500', async () => {
    server.use(http.get(url('/api/v1/accounts'), () => problem(500, 'INTERNAL_ERROR')))
    renderWithProviders(<AccountsPage />)
    const alert = await screen.findByRole('alert', {}, { timeout: 4000 })
    expect(alert).toHaveTextContent('Ocurrió un error inesperado')
    expect(alert).toHaveTextContent('test-correlation-id')
  })

  it('links «Transferir» to the transfer page', async () => {
    server.use(http.get(url('/api/v1/accounts'), () => HttpResponse.json([pyg])))
    renderWithProviders(<AccountsPage />)
    expect(await screen.findByRole('link', { name: 'Transferir' })).toHaveAttribute('href', '/transferir')
  })
})
