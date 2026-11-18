import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { api, type Account, type LedgerEntry, type LedgerEntryPage } from '../../api/client'

export type { Account, LedgerEntry, LedgerEntryPage }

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

export const ENTRIES_PAGE_SIZE = 10

export interface EntriesParams {
  /** First day, YYYY-MM-DD (Paraguay time). */
  from?: string | undefined
  /** Last day, YYYY-MM-DD (Paraguay time). */
  to?: string | undefined
  /** Page number, starting at 0. */
  page: number
}

/** GET /api/v1/accounts/{id}: one account of the authenticated customer. */
export function getAccount(accountId: string, signal?: AbortSignal): Promise<Account> {
  return api.get<Account>(`/api/v1/accounts/${encodeURIComponent(accountId)}`, signal ? { signal } : undefined)
}

export function useAccount(accountId: string) {
  return useQuery({
    queryKey: [...ACCOUNTS_KEY, accountId] as const,
    queryFn: ({ signal }) => getAccount(accountId, signal),
  })
}

/** GET /api/v1/accounts/{id}/entries: one page of ledger entries, most recent first. */
export function listAccountEntries(
  accountId: string,
  { from, to, page }: EntriesParams,
  signal?: AbortSignal,
): Promise<LedgerEntryPage> {
  const query = new URLSearchParams()
  if (from) query.set('from', from)
  if (to) query.set('to', to)
  query.set('page', String(page))
  query.set('size', String(ENTRIES_PAGE_SIZE))
  return api.get<LedgerEntryPage>(
    `/api/v1/accounts/${encodeURIComponent(accountId)}/entries?${query.toString()}`,
    signal ? { signal } : undefined,
  )
}

export function useAccountEntries(accountId: string, params: EntriesParams) {
  return useQuery({
    queryKey: [...ACCOUNTS_KEY, accountId, 'entries', params.from ?? null, params.to ?? null, params.page] as const,
    queryFn: ({ signal }) => listAccountEntries(accountId, params, signal),
    placeholderData: keepPreviousData,
  })
}
