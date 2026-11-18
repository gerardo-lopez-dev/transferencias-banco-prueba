import { useSearchParams } from 'react-router'
import { formatDateTime } from '../../shared/dates'
import { messageForRejection } from '../../shared/errors'
import type { Transfer } from './api'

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

