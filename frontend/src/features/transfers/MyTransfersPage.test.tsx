import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { Route, Routes } from 'react-router'
import { describe, expect, it } from 'vitest'
import { problem, url } from '../../test/handlers'
import { renderWithProviders } from '../../test/renderWithProviders'
import { server } from '../../test/server'
import { MyTransfersPage } from './MyTransfersPage'
import { TransferDetailPage } from './TransferDetailPage'

const base = {
  sourceMaskedNumber: '****1234',
  destinationMaskedNumber: '****4321',
  currency: 'PYG',
  description: 'Alquiler',
  completedAt: '2026-11-17T15:30:00Z',
  reversedAt: null,
  reversedBy: null,
  rejectionReason: null,
}
const completed = { ...base, id: 't1', status: 'COMPLETADA', amount: '500000', createdAt: '2026-11-17T15:30:00Z' }
const rejected = {
  ...base,
  id: 't2',
  status: 'RECHAZADA',
  amount: '900000000',
  createdAt: '2026-11-17T14:00:00Z',
  completedAt: null,
  rejectionReason: 'INSUFFICIENT_FUNDS',
}
const reversed = {
  ...base,
  id: 't3',
  status: 'REVERSADA',
  amount: '250000',
  createdAt: '2026-11-16T10:00:00Z',
  reversedAt: '2026-11-16T12:00:00Z', // 09:00 in Paraguay
  reversedBy: 'operador1',
}

const page = (items: unknown[], pageNo = 0, totalPages = 1) => ({
  items,
  page: pageNo,
  size: 10,
  totalItems: items.length,
  totalPages,
})
const text = (el: HTMLElement) => (el.textContent ?? '').replace(/\u00a0/g, ' ')

function renderPages(route = '/transferencias') {
  return renderWithProviders(
    <Routes>
      <Route path="/transferencias" element={<MyTransfersPage />} />
      <Route path="/transferencias/:id" element={<TransferDetailPage />} />
    </Routes>,
    { route },
  )
}

describe('MyTransfersPage', () => {
  it('lists the transfers with status, reason and reversal date', async () => {
    server.use(http.get(url('/api/v1/transfers'), () => HttpResponse.json(page([completed, rejected, reversed]))))
    renderPages()

    const rows = await screen.findAllByTestId('transfer-row')
    expect(rows).toHaveLength(3)
    expect(text(rows[0]!)).toContain('****1234 → ****4321')
    expect(text(rows[0]!)).toContain('PYG 500.000')
    expect(within(rows[0]!).getByText('Completada')).toBeInTheDocument()
    expect(within(rows[1]!).getByText('Rechazada')).toBeInTheDocument()
    expect(within(rows[1]!).getByText('Saldo insuficiente.')).toBeInTheDocument()
    expect(within(rows[2]!).getByText('Reversada')).toBeInTheDocument()
    expect(text(rows[2]!)).toMatch(/Reversada el .*9:00/)
  })

  it('card view shows amount, status and a link to the detail', async () => {
    server.use(http.get(url('/api/v1/transfers'), () => HttpResponse.json(page([completed, rejected]))))
    renderPages()
    const cards = within(await screen.findByTestId('transfer-cards')).getAllByTestId('transfer-card')
    expect(cards).toHaveLength(2)
    expect(text(cards[0]!)).toContain('PYG 500.000')
    expect(within(cards[0]!).getByText('Completada')).toBeInTheDocument()
    expect(within(cards[1]!).getByText('Saldo insuficiente.')).toBeInTheDocument()
    expect(within(cards[0]!).getByRole('link')).toHaveAttribute('href', `/transferencias/${completed.id}`)
  })

  it('shows both amounts on a cross-currency row and card, and only the sent amount otherwise', async () => {
    const cross = {
      ...completed,
      id: 't4',
      amount: '1500000',
      creditedAmount: '202.70',
      creditedCurrency: 'USD',
      exchangeRate: '7400',
      rateSide: 'SELL',
    }
    server.use(http.get(url('/api/v1/transfers'), () => HttpResponse.json(page([cross, completed]))))
    renderPages()

    const rows = await screen.findAllByTestId('transfer-row')
    expect(text(rows[0]!)).toContain('PYG 1.500.000 → USD 202,70')
    expect(text(rows[1]!)).toContain('PYG 500.000')
    expect(text(rows[1]!)).not.toContain('→ USD')
    const cards = within(screen.getByTestId('transfer-cards')).getAllByTestId('transfer-card')
    expect(text(cards[0]!)).toContain('PYG 1.500.000 → USD 202,70')
  })

  it('shows the credited amount and the rate with its side in the detail', async () => {
    const cross = {
      ...completed,
      id: 't4',
      amount: '1500000',
      creditedAmount: '202.70',
      creditedCurrency: 'USD',
      exchangeRate: '7400',
      rateSide: 'SELL',
    }
    server.use(http.get(url('/api/v1/transfers/t4'), () => HttpResponse.json(cross)))
    renderPages('/transferencias/t4')
    expect(await screen.findByText('Tipo de cambio')).toBeInTheDocument()
    expect(screen.getByText('7.400 (venta)')).toBeInTheDocument()
    expect(screen.getByText('Monto acreditado')).toBeInTheDocument()
    expect(text(screen.getByText('Monto acreditado').nextElementSibling as HTMLElement)).toBe('USD 202,70')
  })

  it('labels a BUY rate as compra and hides the rate rows in the same currency', async () => {
    server.use(
      http.get(url('/api/v1/transfers/t4'), () =>
        HttpResponse.json({
          ...completed,
          id: 't4',
          currency: 'USD',
          amount: '100.00',
          creditedAmount: '730000',
          creditedCurrency: 'PYG',
          exchangeRate: '7300',
          rateSide: 'BUY',
        }),
      ),
      http.get(url('/api/v1/transfers/t1'), () => HttpResponse.json(completed)),
    )
    const first = renderPages('/transferencias/t4')
    expect(await screen.findByText('7.300 (compra)')).toBeInTheDocument()
    first.unmount()
    renderPages('/transferencias/t1')
    await screen.findByText('Alquiler')
    expect(screen.queryByText('Tipo de cambio')).not.toBeInTheDocument()
    expect(screen.queryByText('Monto acreditado')).not.toBeInTheDocument()
  })

  it('shows the empty message', async () => {
    server.use(http.get(url('/api/v1/transfers'), () => HttpResponse.json(page([]))))
    renderPages()
    expect(await screen.findByText('Todavía no hiciste transferencias.')).toBeInTheDocument()
  })

  it('shows the error with the correlation id', async () => {
    server.use(http.get(url('/api/v1/transfers'), () => problem(500, 'INTERNAL_ERROR')))
    renderPages()
    expect(await screen.findByText(/test-correlation-id/, {}, { timeout: 4000 })).toBeInTheDocument()
  })

  it('paginates through the URL', async () => {
    const seen: string[] = []
    server.use(
      http.get(url('/api/v1/transfers'), ({ request }) => {
        const p = new URL(request.url).searchParams
        seen.push(`${p.get('page')}/${p.get('size')}`)
        return HttpResponse.json(page([completed], Number(p.get('page')), 3))
      }),
    )
    renderPages()
    expect(await screen.findByText('Página 1 de 3')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }))
    expect(await screen.findByText('Página 2 de 3')).toBeInTheDocument()
    expect(seen).toEqual(['0/10', '1/10'])
  })

  it('opens the detail from a row and goes back', async () => {
    server.use(
      http.get(url('/api/v1/transfers'), () => HttpResponse.json(page([reversed]))),
      http.get(url('/api/v1/transfers/t3'), () => HttpResponse.json(reversed)),
    )
    renderPages()
    await userEvent.click(await screen.findByTestId('transfer-row'))
    expect(await screen.findByText('operador1')).toBeInTheDocument()
    expect(screen.getByText('Alquiler')).toBeInTheDocument()
    expect(screen.getByText('Reversada por')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('link', { name: /Mis transferencias/ }))
    expect(await screen.findByTestId('transfer-row')).toBeInTheDocument()
  })

  it('shows the rejection reason in the detail', async () => {
    server.use(http.get(url('/api/v1/transfers/t2'), () => HttpResponse.json(rejected)))
    renderPages('/transferencias/t2')
    expect(await screen.findByText('Saldo insuficiente.')).toBeInTheDocument()
  })

  it('shows "not found" for a 404 in the detail', async () => {
    server.use(http.get(url('/api/v1/transfers/nope'), () => problem(404, 'TRANSFER_NOT_FOUND')))
    renderPages('/transferencias/nope')
    expect(await screen.findByText('No encontramos la transferencia.')).toBeInTheDocument()
  })
})
