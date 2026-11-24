import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  api,
  ApiError,
  type OperatorTransfer,
  type OperatorTransferPage,
  type ReversalRequest,
  type Transfer,
} from '../../api/client'

export type { OperatorTransfer, OperatorTransferPage }

export const RECENT_TRANSFERS_KEY = ['operations', 'transfers'] as const
export const RECENT_PAGE_SIZE = 10

/** GET /api/v1/operations/transfers: the transfers of the last 24 hours of all customers. */
export function listRecentTransfers(page: number, signal?: AbortSignal): Promise<OperatorTransferPage> {
  const query = new URLSearchParams({ page: String(page), size: String(RECENT_PAGE_SIZE) })
  return api.get<OperatorTransferPage>(
    `/api/v1/operations/transfers?${query.toString()}`,
    signal ? { signal } : undefined,
  )
}

export function useRecentTransfers(page: number) {
  return useQuery({
    queryKey: [...RECENT_TRANSFERS_KEY, page] as const,
    queryFn: ({ signal }) => listRecentTransfers(page, signal),
    placeholderData: keepPreviousData,
  })
}

export interface ReverseArgs {
  readonly id: string
  /** Optional note; blank means none (the body is then `{}`). */
  readonly reason?: string | undefined
}

/** POST /api/v1/operations/transfers/{id}/reversal. Always sends JSON: the BFF rejects a POST without it (CSRF, 415). */
export function reverseTransfer({ id, reason }: ReverseArgs): Promise<Transfer> {
  const note = reason?.trim()
  const body: ReversalRequest = note ? { reason: note } : {}
  return api.post<Transfer>(`/api/v1/operations/transfers/${encodeURIComponent(id)}/reversal`, body)
}

/**
 * Money mutation: never retried automatically. The list is refreshed on success and on 409
 * (already reversed), so the operator sees the real state.
 */
export function useReverseTransfer() {
  const queryClient = useQueryClient()
  const refresh = () => queryClient.invalidateQueries({ queryKey: RECENT_TRANSFERS_KEY })
  return useMutation({
    mutationFn: reverseTransfer,
    retry: false,
    onSuccess: refresh,
    onError: (error) => {
      if (error instanceof ApiError && error.status === 409) void refresh()
    },
  })
}
