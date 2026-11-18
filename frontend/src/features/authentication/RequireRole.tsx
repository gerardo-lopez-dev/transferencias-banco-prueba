import { Alert, Center, Loader } from '@mantine/core'
import { Navigate, Outlet } from 'react-router'
import { messageFor } from '../../shared/errors'
import type { Role } from './api'
import { homePathFor } from './roles'
import { useSession } from './useSession'

/**
 * Route guard: no session -> /login; another role -> that role's home screen.
 * This is UX only. The real authorization is enforced by the API on every call
 * (the frontend is never a security barrier; CONSTITUTION VI-bis).
 */
export function RequireRole({ role }: { role: Role }) {
  const { data: session, isPending, isError, error } = useSession()

  if (isPending) {
    return (
      <Center h="100vh">
        <Loader aria-label="Cargando" />
      </Center>
    )
  }
  if (isError) return <Alert color="red" m="md">{messageFor(error)}</Alert>
  if (!session) return <Navigate to="/login" replace />
  if (session.role !== role) return <Navigate to={homePathFor(session.role)} replace />
  return <Outlet />
}
