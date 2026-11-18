import { Landmark, Loader2 } from 'lucide-react'
import { Outlet, useNavigate } from 'react-router'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { useLogout } from '../features/authentication/useLogout'
import { useSession } from '../features/authentication/useSession'
import { messageFor } from '../shared/errors'

export function Layout() {
  const navigate = useNavigate()
  const { data: session } = useSession()
  const logout = useLogout()

  const onLogout = () => {
    logout.mutate(undefined, {
      onSuccess: () => {
        void navigate('/login', { replace: true })
      },
      onError: (error) => {
        toast.error(messageFor(error))
      },
    })
  }

  return (
    <div className="min-h-screen bg-muted/40">
      <header className="border-b bg-background">
        <div className="mx-auto flex h-14 max-w-5xl items-center justify-between px-4">
          <div className="flex items-center gap-2 text-primary">
            <Landmark className="size-5" aria-hidden="true" />
            <span className="text-lg font-semibold">Banco Prueba</span>
          </div>
          {session && (
            <div className="flex items-center gap-3">
              <span className="text-sm text-muted-foreground">{session.username}</span>
              <Button variant="outline" size="sm" onClick={onLogout} disabled={logout.isPending}>
                {logout.isPending && <Loader2 className="animate-spin" aria-hidden="true" />}
                Cerrar sesión
              </Button>
            </div>
          )}
        </div>
      </header>
      <main className="mx-auto max-w-5xl px-4 py-8">
        <Outlet />
      </main>
    </div>
  )
}

export function NotFound() {
  return (
    <div className="mx-auto max-w-5xl px-4 py-12">
      <h1 className="text-2xl font-semibold text-primary">Página no encontrada</h1>
      <p className="mt-2 text-muted-foreground">La página que buscás no existe.</p>
    </div>
  )
}
