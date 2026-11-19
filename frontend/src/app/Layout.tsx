import { Landmark, Loader2, Menu } from 'lucide-react'
import { NavLink, Outlet, useNavigate } from 'react-router'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { useLogout } from '../features/authentication/useLogout'
import { useSession } from '../features/authentication/useSession'
import { messageFor } from '../shared/errors'

const navClass = ({ isActive }: { isActive: boolean }) =>
  isActive ? 'font-medium text-primary underline underline-offset-4' : 'text-muted-foreground hover:text-primary'

const clientLinks = [
  { to: '/cuentas', label: 'Mis cuentas' },
  { to: '/transferir', label: 'Transferir' },
  { to: '/transferencias', label: 'Mis transferencias' },
  { to: '/avisos', label: 'Avisos' },
  { to: '/reclamos', label: 'Reclamos' },
] as const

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
          {session?.role === 'CLIENTE' && (
            <nav aria-label="Principal" className="hidden items-center gap-4 text-sm md:flex">
              {clientLinks.map((link) => (
                <NavLink key={link.to} to={link.to} className={navClass}>
                  {link.label}
                </NavLink>
              ))}
            </nav>
          )}
          {session && (
            <div className="hidden items-center gap-3 md:flex">
              <span className="text-sm text-muted-foreground">{session.username}</span>
              <Button variant="outline" size="sm" onClick={onLogout} disabled={logout.isPending}>
                {logout.isPending && <Loader2 className="animate-spin" aria-hidden="true" />}
                Cerrar sesión
              </Button>
            </div>
          )}
          {session && (
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <Button variant="ghost" size="icon" className="md:hidden" aria-label="Abrir menú">
                  <Menu aria-hidden="true" />
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end">
                {session.role === 'CLIENTE' &&
                  clientLinks.map((link) => (
                    <DropdownMenuItem key={link.to} asChild>
                      <NavLink to={link.to}>{link.label}</NavLink>
                    </DropdownMenuItem>
                  ))}
                <DropdownMenuLabel>{session.username}</DropdownMenuLabel>
                <DropdownMenuSeparator />
                <DropdownMenuItem onSelect={onLogout} disabled={logout.isPending}>
                  Cerrar sesión
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          )}
        </div>
      </header>
      <main className="mx-auto max-w-5xl px-4 py-6 sm:py-8">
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
