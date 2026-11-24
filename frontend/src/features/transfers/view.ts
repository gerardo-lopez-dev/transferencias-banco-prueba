import { useSearchParams } from 'react-router'
import { formatDateTime } from '../../shared/dates'
import { messageForRejection } from '../../shared/errors'
import { formatMoney, formatRate } from '../../shared/money'
import type { Transfer } from './api'

type CrossCurrencyFields = Pick<Transfer, 'amount' | 'currency' | 'creditedAmount' | 'creditedCurrency' | 'exchangeRate'>

/** The credited side of a cross-currency transfer, or null when the transfer stayed in one currency. */
function credited(t: CrossCurrencyFields) {
  if (!t.exchangeRate || !t.creditedAmount || !t.creditedCurrency) return null
  return { amount: t.creditedAmount, currency: t.creditedCurrency, rate: t.exchangeRate }
}

/** «PYG 1.500.000», or «PYG 1.500.000 → USD 202,70» when the destination got another currency. */
export function transferAmountLabel(t: CrossCurrencyFields): string {
  const c = credited(t)
  const sent = formatMoney(t.amount, t.currency)
  return c ? `${sent} → ${formatMoney(c.amount, c.currency)}` : sent
}

/** «Llegaron USD 202,70 (tipo 7.400)», or null for a same-currency transfer. */
export function arrivedLabel(t: CrossCurrencyFields): string | null {
  const c = credited(t)
  return c ? `Llegaron ${formatMoney(c.amount, c.currency)} (tipo ${formatRate(c.rate)})` : null
}

/** «7.400 (venta)» for the rate applied, or null for a same-currency transfer. */
export function rateLabel(t: CrossCurrencyFields & Pick<Transfer, 'rateSide'>): string | null {
  if (!t.exchangeRate) return null
  const side = t.rateSide === 'BUY' ? ' (compra)' : t.rateSide === 'SELL' ? ' (venta)' : ''
  return `${formatRate(t.exchangeRate)}${side}`
}

/** The amount credited to the destination, formatted, or null for a same-currency transfer. */
export function creditedLabel(t: CrossCurrencyFields): string | null {
  const c = credited(t)
  return c ? formatMoney(c.amount, c.currency) : null
}

/** The line shown under the status: the rejection reason or the reversal date. */
export function statusNote(transfer: Pick<Transfer, 'status' | 'rejectionReason' | 'reversedAt'>): string | null {
  if (transfer.status === 'RECHAZADA' && transfer.rejectionReason) {
    return messageForRejection(transfer.rejectionReason)
  }
  if (transfer.status === 'REVERSADA' && transfer.reversedAt) {
    return `Reversada el ${formatDateTime(transfer.reversedAt)}`
  }
  return null
}

/** The page number lives in the URL (`?page=`), so reload and share keep it. */
export function usePageParam() {
  const [params, setParams] = useSearchParams()
  const raw = Number(params.get('page') ?? 0)
  const page = Number.isInteger(raw) && raw >= 0 ? raw : 0
  return { page, setPage: (next: number) => setParams({ page: String(next) }) }
}

