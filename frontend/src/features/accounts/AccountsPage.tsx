import { Alert, AlertDescription } from '@/components/ui/alert'
import { Link } from 'react-router'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { ApiError } from '../../api/client'
import { messageFor } from '../../shared/errors'
import { AccountCard } from './AccountCard'
import { useAccounts } from './api'

function AccountsContent() {
  const accounts = useAccounts()

  if (accounts.isPending) {
    return (
      <div className="grid gap-4 md:grid-cols-2" aria-busy="true" aria-label="Cargando cuentas">
        <Skeleton data-testid="account-skeleton" className="h-32 w-full" />
        <Skeleton data-testid="account-skeleton" className="h-32 w-full" />
      </div>
    )
  }

  if (accounts.isError) {
    const correlationId = accounts.error instanceof ApiError ? accounts.error.correlationId : undefined
    return (
      <Alert variant="destructive">
        <AlertDescription>
          <p>{messageFor(accounts.error)}</p>
          {correlationId && <p className="text-xs">Código de seguimiento: {correlationId}</p>}
        </AlertDescription>
      </Alert>
    )
  }

  if (accounts.data.length === 0) {
    return <p className="text-muted-foreground">Todavía no tenés cuentas.</p>
  }

  return (
    <div className="grid gap-4 md:grid-cols-2">
      {accounts.data.map((account) => (
        <AccountCard key={account.id} account={account} />
      ))}
    </div>
  )
}

export function AccountsPage() {
  return (
    <section className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-2xl font-semibold text-primary">Mis cuentas</h2>
        <Button asChild>
          <Link to="/transferir">Transferir</Link>
        </Button>
      </div>
      <AccountsContent />
    </section>
  )
}
