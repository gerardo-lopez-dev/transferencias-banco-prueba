import { QueryClient } from '@tanstack/react-query'

// Money mutations must never be retried automatically (CONSTITUTION VI-bis).
export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: { retry: 1, refetchOnWindowFocus: false },
      mutations: { retry: false },
    },
  })
}

export const queryClient = createQueryClient()
