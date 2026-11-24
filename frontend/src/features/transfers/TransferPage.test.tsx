import { onlineManager } from '@tanstack/react-query'
import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { Route, Routes } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { problem, url } from '../../test/handlers'
import { renderWithProviders } from '../../test/renderWithProviders'
import { server } from '../../test/server'
import { TransferPage } from './TransferPage'

const pyg = { id: 'a1', maskedNumber: '****1234', currency: 'PYG', balance: '15000000', status: 'ACTIVE' }
const usd = { id: 'a2', maskedNumber: '****5678', currency: 'USD', balance: '2500.00', status: 'ACTIVE' }
const inactive = { id: 'a3', maskedNumber: '****9999', currency: 'PYG', balance: '0', status: 'INACTIVE' }

const completed = {
  id: '0b8f6a7e-2c3d-4e5f-8a9b-1c2d3e4f5a6b',
  status: 'COMPLETADA',
  sourceMaskedNumber: '****1234',
  destinationMaskedNumber: '****4321',
  amount: '1500000',
  currency: 'PYG',
  description: 'Alquiler',
  createdAt: '2026-11-18T10:00:00Z',
  completedAt: '2026-11-18T10:00:00Z',
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const text = (el: HTMLElement) => (el.textContent ?? '').replace(/\s/g, ' ')

interface Sent {
  key: string | null
  body: unknown
}

/** Accounts handler plus a POST /api/v1/transfers handler that records every request and answers by `respond`. */
function setup(respond: (call: number) => Response | Promise<Response>) {
  const sent: Sent[] = []
  server.use(
    // Default quote: same currency, so the confirmation shows no estimate. Tests override it with server.use.
    http.post(url('/api/v1/transfers/quote'), async ({ request }) => {
      const body = (await request.json()) as { sourceAccountId: string; destinationAccountNumber: string; amount: string }
      const currency = body.sourceAccountId === 'a2' ? 'USD' : 'PYG'
      return HttpResponse.json({
        destinationMaskedNumber: `****${body.destinationAccountNumber.slice(-4)}`,
        destinationCurrency: currency,
        amount: body.amount,
        currency,
        creditedAmount: body.amount,
        exchangeRate: null,
        rateSide: null,
      })
    }),
    http.get(url('/api/v1/accounts'), () => HttpResponse.json([pyg, usd, inactive])),
    http.post(url('/api/v1/transfers'), async ({ request }) => {
      sent.push({ key: request.headers.get('Idempotency-Key'), body: await request.json() })
      return respond(sent.length)
    }),
  )
  return sent
}

function renderPage(route = '/transferir?from=a1') {
  return renderWithProviders(
    <Routes>
      <Route path="/transferir" element={<TransferPage />} />
      <Route path="/cuentas/:accountId" element={<h1>Detalle de cuenta</h1>} />
    </Routes>,
    { route },
  )
}

type User = ReturnType<typeof userEvent.setup>

async function fill(user: User, amount: string, destination = '2000004321', description?: string) {
  await screen.findByRole('button', { name: 'Continuar' })
  await user.clear(screen.getByLabelText('Número de cuenta de destino'))
  await user.type(screen.getByLabelText('Número de cuenta de destino'), destination)
  await user.clear(screen.getByLabelText('Monto'))
  await user.type(screen.getByLabelText('Monto'), amount)
  if (description) await user.type(screen.getByLabelText('Descripción (opcional)'), description)
}

async function continueAndConfirm(user: User) {
  await user.click(screen.getByRole('button', { name: 'Continuar' }))
  const dialog = await screen.findByRole('alertdialog')
  await user.click(within(dialog).getByRole('button', { name: 'Confirmar' }))
}

describe('TransferPage', () => {
  afterEach(() => onlineManager.setOnline(true))

  it('blocks decimals in a PYG amount and does not open the confirmation', async () => {
    setup(() => HttpResponse.json(completed, { status: 201 }))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500,50')
    await user.click(screen.getByRole('button', { name: 'Continuar' }))

    expect(await screen.findByText(/sin decimales/)).toBeInTheDocument()
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
  })

  it('blocks a "." that is not a thousands separator in a PYG amount (1000.50) and sends nothing', async () => {
    const sent = setup(() => HttpResponse.json(completed, { status: 201 }))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1000.50')
    await user.click(screen.getByRole('button', { name: 'Continuar' }))

    expect(await screen.findByText(/sin decimales/)).toBeInTheDocument()
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
    expect(sent).toHaveLength(0)
  })

  it('lists only active accounts in the source select', async () => {
    setup(() => HttpResponse.json(completed, { status: 201 }))
    const user = userEvent.setup()
    renderPage('/transferir')

    await user.click(await screen.findByLabelText('Cuenta de origen'))
    const options = await screen.findAllByRole('option')
    expect(options.map(text)).toEqual(['****1234 · PYG · PYG 15.000.000', '****5678 · USD · USD 2.500,00'])
    expect(screen.queryByText(/9999/)).not.toBeInTheDocument()
  })

  it('preselects the source from ?from= and shows the daily limit help', async () => {
    setup(() => HttpResponse.json(completed, { status: 201 }))
    renderPage('/transferir?from=a2')

    expect(await screen.findByLabelText('Cuenta de origen')).toHaveTextContent('****5678 · USD')
    expect(text(screen.getByText(/Límite diario/))).toBe('Límite diario: USD 3.000,00')
  })

  it('ignores ?from= pointing at an inactive account', async () => {
    setup(() => HttpResponse.json(completed, { status: 201 }))
    renderPage('/transferir?from=a3')
    expect(await screen.findByLabelText('Cuenta de origen')).toHaveTextContent('Elegí una cuenta')
  })

  it('sends nothing when the user presses «Volver» in the confirmation', async () => {
    const sent = setup(() => HttpResponse.json(completed, { status: 201 }))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1.500.000')
    await user.click(screen.getByRole('button', { name: 'Continuar' }))
    const dialog = await screen.findByRole('alertdialog')
    expect(text(dialog)).toContain('****4321')
    expect(text(dialog)).toContain('PYG 1.500.000')
    expect(text(dialog)).not.toContain('2000004321')
    await user.click(within(dialog).getByRole('button', { name: 'Volver' }))

    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
    expect(sent).toHaveLength(0)
  })

  it('shows the destination currency and no estimate in the same currency', async () => {
    setup(() => HttpResponse.json(completed, { status: 201 }))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500000')
    await user.click(screen.getByRole('button', { name: 'Continuar' }))
    const dialog = await screen.findByRole('alertdialog')

    expect(text(dialog)).toContain('****4321 · PYG')
    expect(text(dialog)).not.toContain('Llegan aprox.')
  })

  it('shows the estimate and the formatted rate between currencies', async () => {
    const sent = setup(() => HttpResponse.json(completed, { status: 201 }))
    const quotes: unknown[] = []
    server.use(
      http.post(url('/api/v1/transfers/quote'), async ({ request }) => {
        quotes.push(await request.json())
        return HttpResponse.json({
          destinationMaskedNumber: '****8765',
          destinationCurrency: 'USD',
          amount: '1500000',
          currency: 'PYG',
          creditedAmount: '202.70',
          exchangeRate: '7400',
          rateSide: 'SELL',
        })
      }),
    )
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1.500.000', '2000008765')
    await user.click(screen.getByRole('button', { name: 'Continuar' }))
    const dialog = await screen.findByRole('alertdialog')

    expect(text(dialog)).toContain('****8765 · USD')
    expect(text(dialog)).toContain('Llegan aprox. USD 202,70 (tipo 7.400)')
    expect(quotes).toEqual([{ sourceAccountId: 'a1', destinationAccountNumber: '2000008765', amount: '1500000' }])
    expect(sent).toHaveLength(0)
  })

  it.each([
    ['DESTINATION_NOT_FOUND', 'No encontramos la cuenta de destino.'],
    ['EXCHANGE_RATE_UNAVAILABLE', 'No hay un tipo de cambio disponible. Probá más tarde.'],
    ['AMOUNT_TOO_SMALL', 'El monto es demasiado chico para convertirlo a la moneda del destino.'],
  ])('shows the message of a 422 %s from the quote and does not open the confirmation', async (code, message) => {
    const sent = setup(() => HttpResponse.json(completed, { status: 201 }))
    server.use(http.post(url('/api/v1/transfers/quote'), () => problem(422, code)))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500000')
    await user.click(screen.getByRole('button', { name: 'Continuar' }))

    expect(await screen.findByText(message)).toBeInTheDocument()
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
    expect(sent).toHaveLength(0)
  })

  it('shows the not-found message of a 404 quote and does not open the confirmation', async () => {
    setup(() => HttpResponse.json(completed, { status: 201 }))
    server.use(http.post(url('/api/v1/transfers/quote'), () => problem(404, 'ACCOUNT_NOT_FOUND')))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500000')
    await user.click(screen.getByRole('button', { name: 'Continuar' }))

    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
  })

  it('does not retry a failed quote by itself', async () => {
    setup(() => HttpResponse.json(completed, { status: 201 }))
    let calls = 0
    server.use(
      http.post(url('/api/v1/transfers/quote'), () => {
        calls += 1
        return problem(503, 'UPSTREAM_UNAVAILABLE')
      }),
    )
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500000')
    await user.click(screen.getByRole('button', { name: 'Continuar' }))
    await screen.findByRole('alert')
    await new Promise((resolve) => setTimeout(resolve, 300))

    expect(calls).toBe(1)
  })

  it('shows what arrived after a cross-currency transfer, and nothing extra in the same currency', async () => {
    const cross = {
      ...completed,
      creditedAmount: '202.70',
      creditedCurrency: 'USD',
      exchangeRate: '7400',
      rateSide: 'SELL',
    }
    setup(() => HttpResponse.json(cross, { status: 201 }))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500000')
    await continueAndConfirm(user)

    expect(await screen.findByText('Llegaron USD 202,70 (tipo 7.400)')).toBeInTheDocument()
  })

  it('does not show "Llegaron" when the transfer stayed in one currency', async () => {
    setup(() => HttpResponse.json({ ...completed, exchangeRate: null, rateSide: null }, { status: 201 }))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500000')
    await continueAndConfirm(user)

    await screen.findByText('Transferencia realizada')
    expect(screen.queryByText(/Llegaron/)).not.toBeInTheDocument()
  })

  it('sends the transfer with its own Idempotency-Key after a quote (the quote carries none)', async () => {
    const sent = setup(() => HttpResponse.json(completed, { status: 201 }))
    let quoteKey: string | null = 'unset'
    server.use(
      http.post(url('/api/v1/transfers/quote'), ({ request }) => {
        quoteKey = request.headers.get('Idempotency-Key')
        return HttpResponse.json({
          destinationMaskedNumber: '****4321',
          destinationCurrency: 'PYG',
          amount: '1500000',
          currency: 'PYG',
          creditedAmount: '1500000',
          exchangeRate: null,
          rateSide: null,
        })
      }),
    )
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500000')
    await continueAndConfirm(user)

    await screen.findByText('Transferencia realizada')
    expect(quoteKey).toBeNull()
    expect(sent).toHaveLength(1)
    expect(sent[0]?.key).toMatch(UUID)
  })

  it('completes a transfer: text amount, UUID key, success card', async () => {
    const sent = setup(() => HttpResponse.json(completed, { status: 201 }))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1.500.000', '2000004321', 'Alquiler')
    await continueAndConfirm(user)

    expect(await screen.findByText('Transferencia realizada')).toBeInTheDocument()
    expect(sent).toHaveLength(1)
    expect(sent[0]?.key).toMatch(UUID)
    expect(sent[0]?.body).toEqual({
      sourceAccountId: 'a1',
      destinationAccountNumber: '2000004321',
      amount: '1500000',
      description: 'Alquiler',
    })
    expect(typeof (sent[0]!.body as { amount: unknown }).amount).toBe('string')
    expect(screen.getByText('****4321')).toBeInTheDocument()
    expect(screen.getByText('****1234')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver movimientos' })).toHaveAttribute('href', '/cuentas/a1')
    expect(screen.getByRole('button', { name: 'Nueva transferencia' })).toBeInTheDocument()
  })

  it('normalises a USD amount with a comma to text with a dot', async () => {
    const sent = setup(() => HttpResponse.json({ ...completed, currency: 'USD', amount: '10.50' }, { status: 201 }))
    const user = userEvent.setup()
    renderPage('/transferir?from=a2')

    await fill(user, '10,5')
    await continueAndConfirm(user)

    await screen.findByText('Transferencia realizada')
    expect(sent[0]?.body).toMatchObject({ amount: '10.50' })
  })

  it('shows «Saldo insuficiente.» on 422 INSUFFICIENT_FUNDS', async () => {
    setup(() =>
      HttpResponse.json(
        { status: 422, code: 'INSUFFICIENT_FUNDS', detail: 'x', correlationId: 'c1', transferId: 'tr-1' },
        { status: 422, headers: { 'Content-Type': 'application/problem+json' } },
      ),
    )
    const user = userEvent.setup()
    renderPage()

    await fill(user, '99000000')
    await continueAndConfirm(user)

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Saldo insuficiente.')
    expect(alert).toHaveTextContent('tr-1')
    expect(screen.queryByRole('button', { name: 'Reintentar' })).not.toBeInTheDocument()
  })

  it('refetches the lists after a rejection too, since a 422 leaves a RECHAZADA transfer', async () => {
    setup(() =>
      HttpResponse.json(
        { status: 422, code: 'INSUFFICIENT_FUNDS', detail: 'x', correlationId: 'c1', transferId: 'tr-1' },
        { status: 422, headers: { 'Content-Type': 'application/problem+json' } },
      ),
    )
    let accountReads = 0
    server.use(
      http.get(url('/api/v1/accounts'), () => {
        accountReads += 1
        return HttpResponse.json([pyg, usd, inactive])
      }),
    )
    const user = userEvent.setup()
    renderPage()

    await fill(user, '99000000')
    const readsBefore = accountReads
    await continueAndConfirm(user)

    await screen.findByRole('alert')
    await vi.waitFor(() => expect(accountReads).toBeGreaterThan(readsBefore))
  })

  it('shows the daily limit message on 422 DAILY_LIMIT_EXCEEDED', async () => {
    setup(() => problem(422, 'DAILY_LIMIT_EXCEEDED'))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1000')
    await continueAndConfirm(user)

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Superaste el límite diario de transferencias para esta moneda.',
    )
  })

  it('retries a timeout with the SAME key and body, and succeeds', async () => {
    const sent = setup((call) =>
      call === 1 ? problem(504, 'UPSTREAM_TIMEOUT') : HttpResponse.json(completed, { status: 201 }),
    )
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500000')
    await continueAndConfirm(user)

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent(
      'No pudimos confirmar la transferencia. Si reintentás desde esta pantalla, no se va a debitar dos veces. Si salís, revisá «Mis transferencias» antes de cargarla de nuevo.',
    )
    await user.click(screen.getByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByText('Transferencia realizada')).toBeInTheDocument()
    expect(sent).toHaveLength(2)
    expect(sent[1]?.key).toBe(sent[0]?.key)
    expect(sent[1]?.body).toEqual(sent[0]?.body)
  })

  it('shows the uncertain outcome and a manual retry when the browser is offline, instead of pausing', async () => {
    setup(() => HttpResponse.error())
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500000')
    await user.click(screen.getByRole('button', { name: 'Continuar' }))
    const dialog = await screen.findByRole('alertdialog')
    onlineManager.setOnline(false)
    await user.click(within(dialog).getByRole('button', { name: 'Confirmar' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos confirmar la transferencia.')
    expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument()
  })

  it('keeps the key when the user resubmits identical data after a timeout', async () => {
    const sent = setup((call) =>
      call === 1 ? problem(503, 'UPSTREAM_UNAVAILABLE') : HttpResponse.json(completed, { status: 201 }),
    )
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1500000')
    await continueAndConfirm(user)
    await screen.findByRole('button', { name: 'Reintentar' })
    await continueAndConfirm(user)

    await screen.findByText('Transferencia realizada')
    expect(sent[1]?.key).toBe(sent[0]?.key)
  })

  it('uses a NEW key for a new attempt after a definitive error', async () => {
    const sent = setup((call) =>
      call === 1 ? problem(422, 'INSUFFICIENT_FUNDS') : HttpResponse.json(completed, { status: 201 }),
    )
    const user = userEvent.setup()
    renderPage()

    await fill(user, '99000000')
    await continueAndConfirm(user)
    await screen.findByText('Saldo insuficiente.')

    await fill(user, '1000')
    await continueAndConfirm(user)

    await screen.findByText('Transferencia realizada')
    expect(sent).toHaveLength(2)
    expect(sent[0]?.key).toMatch(UUID)
    expect(sent[1]?.key).toMatch(UUID)
    expect(sent[1]?.key).not.toBe(sent[0]?.key)
  })

  it('shows the wait message on 429, does not retry by itself and shows no uncertain notice', async () => {
    const sent = setup(() => problem(429, 'RATE_LIMITED', 'Too many requests'))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1000')
    await continueAndConfirm(user)

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Demasiados intentos. Esperá un momento y volvé a probar.')
    expect(alert).not.toHaveTextContent('No pudimos confirmar la transferencia')
    expect(screen.queryByRole('button', { name: 'Reintentar' })).not.toBeInTheDocument()
    await new Promise((resolve) => setTimeout(resolve, 300))
    expect(sent).toHaveLength(1)
  })

  it('shows the generic message with the correlation id on an unexpected error', async () => {
    setup(() => problem(500, 'INTERNAL_ERROR'))
    const user = userEvent.setup()
    renderPage()

    await fill(user, '1000')
    await continueAndConfirm(user)

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Ocurrió un error inesperado')
    expect(alert).toHaveTextContent('Código de seguimiento: test-correlation-id')
  })
})
