import { notifications } from '@mantine/notifications'
import type { QueryClient } from '@tanstack/react-query'
import { ApiError } from '../api/client'
import { clearSession } from '../features/authentication/useSession'

type Navigate = (to: string) => unknown

// The router is created after (and imports) the query client, so the navigation
// function is injected here instead of importing the router: no circular import.
let navigateTo: Navigate | undefined

export function setSessionExpiryNavigator(navigate: Navigate): void {
  navigateTo = navigate
}

/** A 401 from a banking API call (`/api/*`). A 401 from `/bff/session` is not an expiry. */
export function isSessionExpiry(error: unknown): boolean {
  return error instanceof ApiError && error.status === 401 && (error.path?.startsWith('/api/') ?? false)
}

export function handleSessionExpiry(queryClient: QueryClient, error: unknown): void {
  if (!isSessionExpiry(error)) return
  clearSession(queryClient)
  notifications.show({
    id: 'session-expired',
    color: 'yellow',
    message: 'Tu sesión expiró. Volvé a ingresar.',
  })
  if (navigateTo) void navigateTo('/login')
  else window.location.assign('/login')
}
