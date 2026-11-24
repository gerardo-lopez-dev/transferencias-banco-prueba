import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it } from 'vitest'
import { toast } from 'sonner'
import { problem, url } from '../../test/handlers'
import { renderApp } from '../../test/renderApp'
import { server } from '../../test/server'
import { OperationsPage } from './OperationsPage'

afterEach(() => toast.dismiss())

const item = {
  sourceMaskedNumber: '****1234',
  destinationMaskedNumber: '****4321',
  currency: 'PYG',
  description: null,
  rejectionReason: null,
  completedAt: '2026-11-18T15:00:00Z',
  reversedAt: null,
  reversedBy: null,
  createdAt: '2026-11-18T15:00:00Z',
  customerUsername: 'cliente1',
  reversible: false,
}
const open = { ...item, id: 't1', status: 'COMPLETADA', amount: '500000', reversible: true }
const rejected = {
  ...item,
  id: 't2',
  status: 'RECHAZADA',
  amount: '1000',
  rejectionReason: 'SAME_ACCOUNT',
  customerUsername: null,
}
const reversed = { ...open, reversible: false, status: 'REVERSADA', reversedAt: '2026-11-18T16:00:00Z', reversedBy: 'operador1' }

const page = (items: unknown[]) => ({ items, page: 0, size: 10, totalItems: items.length, totalPages: 1 })

function mockList(...pages: unknown[][]) {
  let call = 0
  server.use(
    http.get(url('/api/v1/operations/transfers'), () => {
      const items = pages[Math.min(call, pages.length - 1)]!
      call += 1
      return HttpResponse.json(page(items))
    }),
  )
}

/**
 * Records the reversal body and answers with `respond`. Like the BFF, it rejects a POST that is not JSON
 * (CSRF, ADR-019).
 */
function mockReversal(respond: () => Response) {
  const bodies: string[] = []
  server.use(
    http.post(url('/api/v1/operations/transfers/t1/reversal'), async ({ request }) => {
      if (request.headers.get('Content-Type') !== 'application/json') {
        return HttpResponse.json({ code: 'UNSUPPORTED_MEDIA_TYPE' }, { status: 415 })
      }
      bodies.push(await request.text())
      return respond()
    }),
  )
  return bodies
}

const render = () => renderApp([{ path: '/operaciones', element: <OperationsPage /> }], '/operaciones')

/** jsdom applies no CSS, so cards and table are both in the DOM: scope row assertions to the table. */
const inTable = async () => within(await screen.findByRole('table'))

async function openDialog() {
  await userEvent.click((await inTable()).getByRole('button', { name: 'Reversar' }))
  return screen.findByRole('alertdialog')
}

describe('OperationsPage', () => {
  it('shows the Reversar button only on reversible rows, and "—" without customer', async () => {
    mockList([open, rejected])
    render()
    expect(await screen.findByText('Transferencias de las últimas 24 horas')).toBeInTheDocument()
    expect(await screen.findAllByTestId('operation-row')).toHaveLength(2)
    const table = await inTable()
    expect(table.getAllByRole('button', { name: 'Reversar' })).toHaveLength(1)
    expect(table.getByText('cliente1')).toBeInTheDocument()
    expect(table.getByText('—')).toBeInTheDocument()
    expect(table.getByText('No podés transferir a la misma cuenta.')).toBeInTheDocument()
  })

  it('card view shows amount and status, and its Reversar opens the same reversal dialog', async () => {
    mockList([open, rejected])
    const bodies = mockReversal(() => HttpResponse.json(reversed))
    render()
    const cards = await screen.findAllByTestId('operation-card')
    expect(cards).toHaveLength(2)
    expect(cards[0]!).toHaveTextContent('PYG 500.000')
    expect(within(cards[0]!).getByText('Completada')).toBeInTheDocument()
    expect(cards[1]!).toHaveTextContent('Rechazada')
    expect(within(cards[1]!).queryByRole('button', { name: 'Reversar' })).not.toBeInTheDocument()
    await userEvent.click(within(cards[0]!).getByRole('button', { name: 'Reversar' }))
    expect(await screen.findByRole('alertdialog')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar reversa' }))
    expect(await screen.findByText('Transferencia reversada.')).toBeInTheDocument()
    expect(bodies).toEqual(['{}'])
  })

  it('shows both amounts on a cross-currency row and card', async () => {
    const cross = { ...open, id: 't5', amount: '1500000', creditedAmount: '202.70', creditedCurrency: 'USD', exchangeRate: '7400', rateSide: 'SELL' }
    mockList([cross, open])
    render()
    const rows = await screen.findAllByTestId('operation-row')
    expect(rows[0]!).toHaveTextContent('PYG 1.500.000 → USD 202,70')
    expect(rows[1]!).toHaveTextContent('PYG 500.000')
    expect(rows[1]!).not.toHaveTextContent('→ USD')
    expect(screen.getAllByTestId('operation-card')[0]!).toHaveTextContent('PYG 1.500.000 → USD 202,70')
  })

  it('the reversal confirmation says what is debited from the destination and returned to the source', async () => {
    const cross = { ...open, amount: '1500000', creditedAmount: '202.70', creditedCurrency: 'USD', exchangeRate: '7400', rateSide: 'SELL' }
    mockList([cross])
    render()
    const dialog = await openDialog()
    expect(dialog).toHaveTextContent('Se debitan USD 202,70 de la cuenta de destino y se devuelven PYG 1.500.000 a la de origen.')
  })

  it('the reversal confirmation of a same-currency transfer is unchanged', async () => {
    mockList([open])
    render()
    const dialog = await openDialog()
    expect(dialog).toHaveTextContent('PYG 500.000 de ****1234 a ****4321. Se devuelve el dinero a la cuenta de origen.')
    expect(dialog).not.toHaveTextContent('Se debitan')
  })

  it('shows the empty message', async () => {
    mockList([])
    render()
    expect(await screen.findByText('No hay transferencias en las últimas 24 horas.')).toBeInTheDocument()
  })

  it('"Volver" sends nothing', async () => {
    mockList([open])
    const bodies = mockReversal(() => HttpResponse.json(reversed))
    render()
    await openDialog()
    await userEvent.click(screen.getByRole('button', { name: 'Volver' }))
    await waitFor(() => expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument())
    expect(bodies).toEqual([])
  })

  it('reverses, sends the reason, toasts and refreshes the list', async () => {
    mockList([open], [reversed])
    const bodies = mockReversal(() => HttpResponse.json(reversed))
    render()
    await openDialog()
    await userEvent.type(screen.getByLabelText('Motivo (opcional)'), 'Error del cliente')
    expect(screen.getByText('17/140')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar reversa' }))
    expect(await screen.findByText('Transferencia reversada.')).toBeInTheDocument()
    expect(JSON.parse(bodies[0]!)).toEqual({ reason: 'Error del cliente' })
    expect(await screen.findAllByText(/Reversada el/)).not.toHaveLength(0)
    expect(screen.queryByRole('button', { name: 'Reversar' })).not.toBeInTheDocument()
  })

  it('sends an empty JSON object when no reason is typed', async () => {
    mockList([open], [reversed])
    const bodies = mockReversal(() => HttpResponse.json(reversed))
    render()
    await openDialog()
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar reversa' }))
    await screen.findByText('Transferencia reversada.')
    expect(bodies).toEqual(['{}'])
  })

  it('on 409 warns and refreshes the list', async () => {
    mockList([open], [reversed])
    mockReversal(() => problem(409, 'TRANSFER_ALREADY_REVERSED'))
    render()
    await openDialog()
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar reversa' }))
    expect(await screen.findByText('Esta transferencia ya estaba reversada.')).toBeInTheDocument()
    expect(await screen.findAllByText(/Reversada el/)).not.toHaveLength(0)
  })

  it.each([
    ['REVERSAL_INSUFFICIENT_FUNDS', 'La cuenta de destino no tiene saldo para devolver el dinero.'],
    ['REVERSAL_WINDOW_EXPIRED', 'Pasaron más de 24 horas desde que se completó.'],
  ])('on 422 %s shows the message inside the dialog', async (code, message) => {
    mockList([open])
    mockReversal(() => problem(422, code))
    render()
    const dialog = await openDialog()
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar reversa' }))
    expect(await screen.findByText(message)).toBeInTheDocument()
    expect(dialog).toBeInTheDocument()
    expect(screen.getByText(/test-correlation-id/)).toBeInTheDocument()
  })
})
