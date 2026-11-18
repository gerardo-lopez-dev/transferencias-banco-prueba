import { Landmark } from 'lucide-react'
import { Link } from 'react-router'
import { Badge } from '@/components/ui/badge'
import { Card, CardContent, CardHeader } from '@/components/ui/card'
import { cn } from '@/lib/utils'
import { formatMoney } from '../../shared/money'
import type { Account } from './api'

/** One account: masked number as sent by the API, currency, status and balance (shown, never computed). */
export function AccountCard({ account }: { account: Account }) {
  const inactive = account.status === 'INACTIVE'
  return (
    <Link
      to={`/cuentas/${account.id}`}
      aria-label={`Ver movimientos de ${account.maskedNumber}`}
      className="block rounded-xl outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
    >
    <Card
      data-testid="account-card"
      className={cn('transition-colors hover:bg-accent/40', inactive && 'opacity-60')}
    >
      <CardHeader className="flex flex-row items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <Landmark className="size-5 text-primary" aria-hidden="true" />
          <span className="font-mono text-lg font-medium">{account.maskedNumber}</span>
        </div>
        <div className="flex items-center gap-2">
          {inactive && <Badge variant="secondary">Inactiva</Badge>}
          <Badge variant="outline">{account.currency}</Badge>
        </div>
      </CardHeader>
      <CardContent className="text-right">
        <p className="text-sm text-muted-foreground">Saldo disponible</p>
        <p className="text-2xl font-semibold tabular-nums">{formatMoney(account.balance, account.currency)}</p>
      </CardContent>
    </Card>
    </Link>
  )
}
