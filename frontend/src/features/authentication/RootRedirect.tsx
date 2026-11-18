import { Navigate } from 'react-router'
import { FullScreenSpinner } from './Spinner'
import { homePathFor } from './roles'
import { useSession } from './useSession'

/** `/`: goes to the home of the session's role, or to /login without a session. */
export function RootRedirect() {
  const { data: session, isPending } = useSession()
  if (isPending) return <FullScreenSpinner />
  return <Navigate to={session ? homePathFor(session.role) : '/login'} replace />
}
