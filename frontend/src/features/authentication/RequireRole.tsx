import { Alert, AlertDescription } from '@/components/ui/alert'
import { Navigate, Outlet } from 'react-router'
import { messageFor } from '../../shared/errors'
import type { Role } from './api'
import { FullScreenSpinner } from './Spinner'
import { homePathFor } from './roles'
import { useSession } from './useSession'

/**
 * Route guard: no session -> /login; another role -> that role's home screen.
 * This is UX only. The real authorization is enforced by the API on every call
 * (the frontend is never a security barrier; CONSTITUTION VI-bis).
 */
export function RequireRole({ role }: { role: Role }) {
  const { data: session, isPending, isError, error } = useSession()

  if (isPending) return <FullScreenSpinner />
  if (isError) {
    return (
      <Alert variant="destructive" className="m-4 w-auto">
        <AlertDescription>{messageFor(error)}</AlertDescription>
      </Alert>
    )
  }
  if (!session) return <Navigate to="/login" replace />
  if (session.role !== role) return <Navigate to={homePathFor(session.role)} replace />
  return <Outlet />
}
