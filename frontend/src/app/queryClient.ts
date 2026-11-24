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
      mutations: {
        // Money mutations must never be retried automatically (CONSTITUTION VI-bis).
        retry: false,
        // Never pause a mutation while offline: TanStack would hold it and send it alone when the
        // network returns. With 'always', fetch fails at once with a TypeError, which
        // `isUncertainOutcome` treats as uncertain, so the user retries by hand with the same key.
        networkMode: 'always',
      },
    },
  })
  return client
}

export const queryClient = createQueryClient()
