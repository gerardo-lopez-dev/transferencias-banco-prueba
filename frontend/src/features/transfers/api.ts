import { useMutation, useQueryClient } from '@tanstack/react-query'
import { api, type Transfer, type TransferRequest } from '../../api/client'
import { ACCOUNTS_KEY } from '../accounts/api'

export type { Transfer, TransferRequest }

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
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ACCOUNTS_KEY }),
  })
}
