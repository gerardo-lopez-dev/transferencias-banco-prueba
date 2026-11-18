import { MutationCache, QueryCache, QueryClient } from '@tanstack/react-query'
import { ApiError } from '../api/client'
import { handleSessionExpiry } from './sessionExpiry'

export function createQueryClient(): QueryClient {
  const client: QueryClient = new QueryClient({
    // A 401 from any `/api/*` call means the session is gone (CONSTITUTION VI-bis).
    queryCache: new QueryCache({ onError: (error) => handleSessionExpiry(client, error) }),
    mutationCache: new MutationCache({ onError: (error) => handleSessionExpiry(client, error) }),
    defaultOptions: {
      queries: {
        // Never retry client errors (401/403/404...): only transient failures.
        retry: (failureCount, error) =>
          failureCount < 1 && !(error instanceof ApiError && error.status >= 400 && error.status < 500),
        refetchOnWindowFocus: false,
      },
      // Money mutations must never be retried automatically (CONSTITUTION VI-bis).
      mutations: { retry: false },
    },
  })
  return client
}

export const queryClient = createQueryClient()
