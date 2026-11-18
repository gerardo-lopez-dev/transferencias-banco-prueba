import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, type Transfer, type TransferPage, type TransferRequest } from '../../api/client'
import { ACCOUNTS_KEY } from '../accounts/api'
import { NOTIFICATIONS_KEY } from '../notifications/api'

export type { Transfer, TransferPage, TransferRequest }

export const TRANSFERS_KEY = ['transfers'] as const
export const TRANSFERS_PAGE_SIZE = 10

/** GET /api/v1/transfers: one page of the customer's transfers, most recent first. */
export function listTransfers(page: number, signal?: AbortSignal): Promise<TransferPage> {
  const query = new URLSearchParams({ page: String(page), size: String(TRANSFERS_PAGE_SIZE) })
  return api.get<TransferPage>(`/api/v1/transfers?${query.toString()}`, signal ? { signal } : undefined)
}

export function useTransfers(page: number) {
  return useQuery({
    queryKey: [...TRANSFERS_KEY, 'list', page] as const,
    queryFn: ({ signal }) => listTransfers(page, signal),
    placeholderData: keepPreviousData,
  })
}

/** GET /api/v1/transfers/{id}: one transfer of the authenticated customer. */
export function getTransfer(id: string, signal?: AbortSignal): Promise<Transfer> {
  return api.get<Transfer>(`/api/v1/transfers/${encodeURIComponent(id)}`, signal ? { signal } : undefined)
}

export function useTransferDetail(id: string) {
  return useQuery({
    queryKey: [...TRANSFERS_KEY, 'detail', id] as const,
    queryFn: ({ signal }) => getTransfer(id, signal),
  })
}

/** Client-side timeout of a transfer request (longer than the BFF's API_TIMEOUT_MS). */
export const TRANSFER_TIMEOUT_MS = 15000

/** One transfer attempt: the body and the idempotency key that identifies it. A retry resends both unchanged. */
export interface TransferAttempt {
  readonly key: string
  readonly body: TransferRequest
}

/** POST /api/v1/transfers with the `Idempotency-Key` header. */
export function createTransfer({ key, body }: TransferAttempt): Promise<Transfer> {
  return api.post<Transfer>('/api/v1/transfers', body, {
    headers: { 'Idempotency-Key': key },
    signal: AbortSignal.timeout(TRANSFER_TIMEOUT_MS),
  })
}

/**
 * Money mutation: never retried automatically (`retry: false`, CONSTITUTION VI-bis.6).
 * On success the accounts (balances) and their entries are refetched.
 */
export function useTransfer() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: createTransfer,
    retry: false,
    // Settled, not only success: a 422 also leaves a RECHAZADA transfer, and an uncertain outcome
    // (timeout) may have completed one, so the lists must be fetched again in every case.
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: ACCOUNTS_KEY }),
        queryClient.invalidateQueries({ queryKey: TRANSFERS_KEY }),
        queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY }),
      ]),
  })
}
