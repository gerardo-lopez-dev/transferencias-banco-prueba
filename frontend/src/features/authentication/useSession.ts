import { useQuery } from '@tanstack/react-query'
import { ApiError } from '../../api/client'
import { getSession, type SessionInfo } from './api'

export const SESSION_KEY = ['session'] as const

/** Resolves to the session, or `null` when there is none (401 NO_SESSION is not an error). */
export async function fetchSession(signal?: AbortSignal): Promise<SessionInfo | null> {
  try {
    return await getSession(signal)
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return null
    throw error
  }
}

export function useSession() {
  return useQuery({
    queryKey: SESSION_KEY,
    queryFn: ({ signal }) => fetchSession(signal),
    retry: false,
    staleTime: 60_000,
  })
}
