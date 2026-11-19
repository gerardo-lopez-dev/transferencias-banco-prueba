import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { problem, url } from '../../test/handlers'
import { renderWithProviders } from '../../test/renderWithProviders'
import { server } from '../../test/server'
import { AccountDetailPage } from './AccountDetailPage'

const ID = 'cccccccc-0000-0000-0000-000000000001'
const account = { id: ID, maskedNumber: '****1234', currency: 'PYG', balance: '15000000', status: 'ACTIVE' }

const debit = {
  id: 'e1',
  occurredAt: '2026-11-17T15:30:00Z', // 12:30 in Paraguay (UTC-3)
  type: 'DEBIT',
  amount: '3500000',
  balanceAfter: '11500000',
  description: 'Alquiler',
  counterpartyMaskedNumber: '****5678',
}
const credit = {
  id: 'e2',
  occurredAt: '2026-11-16T10:00:00Z',
  type: 'CREDIT',
  amount: '1000000',
  balanceAfter: '15000000',
  description: 'Sueldo',
  counterpartyMaskedNumber: null,
}

const pageOf = (page: number, totalPages = 4, items: unknown[] = [debit, credit]) => ({
  items,
  page,
  size: 10,
  totalItems: totalPages * 10,
  totalPages,
})

// Intl uses non-breaking spaces between the code and the digits.
const text = (el: HTMLElement) => (el.textContent ?? '').replace(/ /g, ' ')

/** Mocks the account and records the URL of each entries request. */
function mockApi(respond: (u: URL) => Response | Promise<Response> = (u) =>
  HttpResponse.json(pageOf(Number(u.searchParams.get('page') ?? 0)))) {
  const seen: URL[] = []
  server.use(
    http.get(url(`/api/v1/accounts/${ID}`), () => HttpResponse.json(account)),
    http.get(url(`/api/v1/accounts/${ID}/entries`), ({ request }) => {
      const u = new URL(request.url)
      seen.push(u)
      return respond(u)
    }),
  )
  return seen
}

function renderPage(route = `/cuentas/${ID}`) {
  return renderWithProviders(
    <Routes>
      <Route path="/cuentas/:accountId" element={<AccountDetailPage />} />
    </Routes>,
    { route },
  )
}

beforeEach(() => {
  // 2026-11-18 12:00 in Paraguay. Only Date is faked, so timers and user-event keep working.
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date('2026-11-18T15:00:00Z'))
})
afterEach(() => vi.useRealTimers())

describe('AccountDetailPage', () => {
  it('shows the header and the formatted entries table', async () => {
    const seen = mockApi()
    renderPage()

    expect(await screen.findByRole('heading', { name: '****1234' })).toBeInTheDocument()
    expect(screen.getByText('PYG')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Mis cuentas/ })).toHaveAttribute('href', '/cuentas')
    expect(screen.getByRole('link', { name: 'Transferir' })).toHaveAttribute('href', `/transferir?from=${ID}`)

    const rows = await screen.findAllByTestId('entry-row')
    expect(rows).toHaveLength(2)
    expect(text(rows[0]!)).toContain('− PYG 3.500.000')
    expect(text(rows[0]!)).toContain('PYG 11.500.000')
    expect(text(rows[0]!)).toContain('Alquiler')
    expect(text(rows[0]!)).toContain('****5678')
    expect(text(rows[0]!)).toContain('12:30')
    expect(text(rows[1]!)).toContain('+ PYG 1.000.000')
    expect(screen.getByText('Página 1 de 4')).toBeInTheDocument()
    expect(seen[0]!.searchParams.get('size')).toBe('10')
    expect(seen[0]!.searchParams.get('page')).toBe('0')
    expect(seen[0]!.searchParams.has('from')).toBe(false)
  })

  it('card view shows amount, description and balance of each entry', async () => {
    mockApi()
    renderPage()
    const cards = within(await screen.findByTestId('entry-cards')).getAllByTestId('entry-card')
    expect(cards).toHaveLength(2)
    expect(cards[0]!).toHaveTextContent('− PYG 3.500.000')
    expect(cards[0]!).toHaveTextContent('Alquiler')
    expect(cards[0]!).toHaveTextContent('PYG 11.500.000')
    expect(cards[1]!).toHaveTextContent('+ PYG 1.000.000')
  })

  it('pages with Siguiente and Anterior and disables the edges', async () => {
    const seen = mockApi()
    const user = userEvent.setup()
    renderPage()

    await screen.findAllByTestId('entry-row')
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeDisabled()

    await user.click(screen.getByRole('button', { name: 'Siguiente' }))
    expect(await screen.findByText('Página 2 de 4')).toBeInTheDocument()
    expect(seen.at(-1)!.searchParams.get('page')).toBe('1')
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeEnabled()

    await user.click(screen.getByRole('button', { name: 'Anterior' }))
    expect(await screen.findByText('Página 1 de 4')).toBeInTheDocument()
  })

  it('disables Siguiente on the last page', async () => {
    mockApi()
    renderPage(`/cuentas/${ID}?page=3`)
    expect(await screen.findByText('Página 4 de 4')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Siguiente' })).toBeDisabled()
  })

  it('sends from, to and page=0 when a preset is chosen', async () => {
    const seen = mockApi()
    const user = userEvent.setup()
    renderPage(`/cuentas/${ID}?page=2`)
    await screen.findAllByTestId('entry-row')

    await user.click(screen.getByRole('button', { name: 'Período' }))
    await user.click(await screen.findByRole('button', { name: 'Últimos 7 días' }))

    await waitFor(() => expect(seen.at(-1)!.searchParams.get('from')).toBe('2026-11-12'))
    expect(seen.at(-1)!.searchParams.get('to')).toBe('2026-11-18')
    expect(seen.at(-1)!.searchParams.get('page')).toBe('0')
    expect(screen.getByRole('button', { name: 'Período' })).toHaveTextContent('12/11/2026 – 18/11/2026')
  })

  it('computes the month preset from the first day of the month', async () => {
    const seen = mockApi()
    const user = userEvent.setup()
    renderPage()
    await screen.findAllByTestId('entry-row')

    await user.click(screen.getByRole('button', { name: 'Período' }))
    await user.click(await screen.findByRole('button', { name: 'Este mes' }))

    await waitFor(() => expect(seen.at(-1)!.searchParams.get('from')).toBe('2026-11-01'))
    expect(seen.at(-1)!.searchParams.get('to')).toBe('2026-11-18')
  })

  it('removes from and to with Limpiar', async () => {
    const seen = mockApi()
    const user = userEvent.setup()
    renderPage(`/cuentas/${ID}?from=2026-11-01&to=2026-11-10&page=1`)
    await screen.findAllByTestId('entry-row')

    await user.click(screen.getByRole('button', { name: 'Limpiar' }))

    await waitFor(() => expect(seen.at(-1)!.searchParams.has('from')).toBe(false))
    expect(seen.at(-1)!.searchParams.has('to')).toBe(false)
    expect(seen.at(-1)!.searchParams.get('page')).toBe('0')
    expect(screen.getByRole('button', { name: 'Período' })).toHaveTextContent('Elegí un período')
  })

  it('reads the filter and the page from the URL on load', async () => {
    const seen = mockApi()
    renderPage(`/cuentas/${ID}?from=2026-11-01&to=2026-11-18&page=1`)

    expect(await screen.findByText('Página 2 de 4')).toBeInTheDocument()
    expect(seen[0]!.searchParams.get('from')).toBe('2026-11-01')
    expect(seen[0]!.searchParams.get('to')).toBe('2026-11-18')
    expect(seen[0]!.searchParams.get('page')).toBe('1')
    expect(screen.getByRole('button', { name: 'Período' })).toHaveTextContent('01/11/2026 – 18/11/2026')
  })

  it('ignores invalid URL params', async () => {
    const seen = mockApi()
    renderPage(`/cuentas/${ID}?from=nope&to=2026-13-40&page=-3`)
    await screen.findAllByTestId('entry-row')
    expect(seen[0]!.searchParams.has('from')).toBe(false)
    expect(seen[0]!.searchParams.has('to')).toBe(false)
    expect(seen[0]!.searchParams.get('page')).toBe('0')
  })

  it('shows skeleton rows while loading', async () => {
    mockApi(() => new Promise<never>(() => {}))
    renderPage()
    expect((await screen.findAllByTestId('entry-skeleton')).length).toBeGreaterThan(0)
  })

  it('shows a message when there are no entries', async () => {
    mockApi(() => HttpResponse.json(pageOf(0, 0, [])))
    renderPage()
    expect(await screen.findByText('No hay movimientos en este período.')).toBeInTheDocument()
  })

  it('shows the error and the correlation id when the entries fail', async () => {
    mockApi(() => problem(500, 'INTERNAL_ERROR'))
    renderPage()
    const alert = await screen.findByRole('alert', {}, { timeout: 4000 })
    expect(alert).toHaveTextContent('Ocurrió un error inesperado')
    expect(alert).toHaveTextContent('Código de seguimiento: test-correlation-id')
  })

  it('says the account was not found on a 404', async () => {
    server.use(http.get(url(`/api/v1/accounts/${ID}`), () => problem(404, 'ACCOUNT_NOT_FOUND')))
    renderPage()
    expect(await screen.findByText('No encontramos la cuenta.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Mis cuentas/ })).toHaveAttribute('href', '/cuentas')
  })
})
