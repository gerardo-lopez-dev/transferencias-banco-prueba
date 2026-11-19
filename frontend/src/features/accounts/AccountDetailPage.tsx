import { ArrowLeft } from 'lucide-react'
import { Link, useParams } from 'react-router'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import { ApiError } from '../../api/client'
import { formatDateTime } from '../../shared/dates'
import { messageFor } from '../../shared/errors'
import { formatMoney } from '../../shared/money'
import { useAccount, useAccountEntries, type Account, type LedgerEntry } from './api'
import { DateRangePicker } from './DateRangePicker'
import { useEntriesFilter } from './useEntriesFilter'

function ErrorAlert({ error }: { error: unknown }) {
  const correlationId = error instanceof ApiError ? error.correlationId : undefined
  return (
    <Alert variant="destructive">
      <AlertDescription>
        <p>{messageFor(error)}</p>
        {correlationId && <p className="text-xs">Código de seguimiento: {correlationId}</p>}
      </AlertDescription>
    </Alert>
  )
}

function EntryRow({ entry, account }: { entry: LedgerEntry; account: Account }) {
  const sign = entry.type === 'DEBIT' ? '−' : '+'
  return (
    <TableRow data-testid="entry-row">
      <TableCell className="whitespace-nowrap">{formatDateTime(entry.occurredAt)}</TableCell>
      <TableCell>
        <span>{entry.description}</span>
        {entry.counterpartyMaskedNumber && (
          <span className="block font-mono text-xs text-muted-foreground">
            {entry.counterpartyMaskedNumber}
          </span>
        )}
      </TableCell>
      <TableCell className="text-right whitespace-nowrap tabular-nums">
        {sign} {formatMoney(entry.amount, account.currency)}
      </TableCell>
      <TableCell className="hidden text-right whitespace-nowrap tabular-nums sm:table-cell">
        {formatMoney(entry.balanceAfter, account.currency)}
      </TableCell>
    </TableRow>
  )
}

function EntryCard({ entry, account }: { entry: LedgerEntry; account: Account }) {
  const sign = entry.type === 'DEBIT' ? '−' : '+'
  return (
    <li data-testid="entry-card" className="space-y-1 rounded-lg border bg-card p-4 break-words">
      <div className="flex items-start justify-between gap-2">
        <span className="text-lg font-semibold tabular-nums">
          {sign} {formatMoney(entry.amount, account.currency)}
        </span>
        <span className="text-sm text-muted-foreground">{formatDateTime(entry.occurredAt)}</span>
      </div>
      <p>{entry.description}</p>
      {entry.counterpartyMaskedNumber && (
        <p className="font-mono text-xs text-muted-foreground">{entry.counterpartyMaskedNumber}</p>
      )}
      <p className="text-sm text-muted-foreground">
        Saldo: <span className="tabular-nums">{formatMoney(entry.balanceAfter, account.currency)}</span>
      </p>
    </li>
  )
}

function EntriesSection({ account }: { account: Account }) {
  const { filter, setRange, setPage } = useEntriesFilter()
  const entries = useAccountEntries(account.id, filter)

  let body
  if (entries.isPending) {
    body = (
      <div className="space-y-2" aria-busy="true" aria-label="Cargando movimientos">
        {[0, 1, 2, 3, 4].map((i) => (
          <Skeleton key={i} data-testid="entry-skeleton" className="h-10 w-full" />
        ))}
      </div>
    )
  } else if (entries.isError) {
    body = <ErrorAlert error={entries.error} />
  } else if (entries.data.items.length === 0) {
    body = <p className="text-muted-foreground">No hay movimientos en este período.</p>
  } else {
    const { items, page, totalPages } = entries.data
    body = (
      <>
        <ul data-testid="entry-cards" className="space-y-3 md:hidden">
          {items.map((entry) => (
            <EntryCard key={entry.id} entry={entry} account={account} />
          ))}
        </ul>
        <div className="hidden md:block">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Fecha</TableHead>
                <TableHead>Descripción</TableHead>
                <TableHead className="text-right">Monto</TableHead>
                <TableHead className="hidden text-right sm:table-cell">Saldo</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {items.map((entry) => (
                <EntryRow key={entry.id} entry={entry} account={account} />
              ))}
            </TableBody>
          </Table>
        </div>
        <nav aria-label="Paginación" className="flex items-center justify-between gap-2">
          <Button variant="outline" disabled={page <= 0} onClick={() => setPage(page - 1)}>
            Anterior
          </Button>
          <span className="text-sm text-muted-foreground">
            Página {page + 1} de {totalPages}
          </span>
          <Button variant="outline" disabled={page + 1 >= totalPages} onClick={() => setPage(page + 1)}>
            Siguiente
          </Button>
        </nav>
      </>
    )
  }

  return (
    <div className="space-y-4">
      <DateRangePicker from={filter.from} to={filter.to} onChange={setRange} />
      {body}
    </div>
  )
}

function BackLink() {
  return (
    <Link
      to="/cuentas"
      className="inline-flex items-center gap-1 text-sm text-primary underline-offset-4 hover:underline"
    >
      <ArrowLeft className="size-4" aria-hidden="true" />
      Mis cuentas
    </Link>
  )
}

export function AccountDetailPage() {
  const { accountId = '' } = useParams()
  const account = useAccount(accountId)

  if (account.isPending) {
    return (
      <section className="space-y-4" aria-busy="true" aria-label="Cargando cuenta">
        <Skeleton className="h-8 w-64" />
        <Skeleton className="h-40 w-full" />
      </section>
    )
  }

  if (account.isError) {
    const notFound = account.error instanceof ApiError && account.error.status === 404
    return (
      <section className="space-y-4">
        <BackLink />
        {notFound ? (
          <p className="text-muted-foreground">No encontramos la cuenta.</p>
        ) : (
          <ErrorAlert error={account.error} />
        )}
      </section>
    )
  }

  const data = account.data
  return (
    <section className="space-y-6">
      <BackLink />
      <header className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <h2 className="font-mono text-2xl font-semibold text-primary">{data.maskedNumber}</h2>
          <Badge variant="outline">{data.currency}</Badge>
        </div>
        <div className="flex flex-wrap items-center gap-4">
          {data.status === 'ACTIVE' && (
            <Button asChild>
              <Link to={`/transferir?from=${encodeURIComponent(data.id)}`}>Transferir</Link>
            </Button>
          )}
          <div className="text-right">
            <p className="text-sm text-muted-foreground">Saldo disponible</p>
            <p className="text-2xl font-semibold tabular-nums">{formatMoney(data.balance, data.currency)}</p>
          </div>
        </div>
      </header>
      <EntriesSection account={data} />
    </section>
  )
}
