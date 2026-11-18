import { useQuery } from '@tanstack/react-query'
import { api, type Account } from '../../api/client'

export type { Account }

export const ACCOUNTS_KEY = ['accounts'] as const

/** GET /api/v1/accounts: the accounts of the authenticated customer. */
export function listAccounts(signal?: AbortSignal): Promise<Account[]> {
  return api.get<Account[]>('/api/v1/accounts', signal ? { signal } : undefined)
}

export function useAccounts() {
  return useQuery({
    queryKey: ACCOUNTS_KEY,
    queryFn: ({ signal }) => listAccounts(signal),
  })
}
