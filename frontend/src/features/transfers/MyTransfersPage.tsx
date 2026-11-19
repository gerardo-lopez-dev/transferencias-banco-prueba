import { Link, useNavigate } from 'react-router'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { formatDateTime } from '../../shared/dates'
import { formatMoney } from '../../shared/money'
import { useTransfers, type Transfer } from './api'
import { ErrorAlert, Pagination, StatusBadge } from './parts'
import { statusNote, usePageParam } from './view'

function TransferRow({ transfer }: { transfer: Transfer }) {
  const navigate = useNavigate()
  const note = statusNote(transfer)
  const href = `/transferencias/${transfer.id}`
  return (
    <TableRow data-testid="transfer-row" className="cursor-pointer" onClick={() => void navigate(href)}>
      <TableCell className="whitespace-nowrap">
        <Link
          to={href}
          className="text-primary underline-offset-4 hover:underline"
          onClick={(e) => e.stopPropagation()}
        >
          {formatDateTime(transfer.createdAt)}
        </Link>
      </TableCell>
      <TableCell className="font-mono whitespace-nowrap">
        {transfer.sourceMaskedNumber} → {transfer.destinationMaskedNumber}
      </TableCell>
      <TableCell className="text-right whitespace-nowrap tabular-nums">
        {formatMoney(transfer.amount, transfer.currency)}
      </TableCell>
      <TableCell>
        <StatusBadge status={transfer.status} />
        {note && <span className="block text-xs text-muted-foreground">{note}</span>}
      </TableCell>
    </TableRow>
  )
}

function TransferCard({ transfer }: { transfer: Transfer }) {
  const note = statusNote(transfer)
  return (
    <li data-testid="transfer-card" className="rounded-lg border bg-card p-4">
      <Link to={`/transferencias/${transfer.id}`} className="block space-y-2 break-words">
        <div className="flex items-start justify-between gap-2">
          <span className="text-lg font-semibold tabular-nums">{formatMoney(transfer.amount, transfer.currency)}</span>
          <StatusBadge status={transfer.status} />
        </div>
        <p className="text-sm text-muted-foreground">{formatDateTime(transfer.createdAt)}</p>
        <p className="font-mono text-sm">
          {transfer.sourceMaskedNumber} → {transfer.destinationMaskedNumber}
        </p>
        {note && <p className="text-xs text-muted-foreground">{note}</p>}
      </Link>
    </li>
  )
}

export function MyTransfersPage() {
  const { page, setPage } = usePageParam()
  const transfers = useTransfers(page)

  let body
  if (transfers.isPending) {
    body = (
      <div className="space-y-2" aria-busy="true" aria-label="Cargando transferencias">
        {[0, 1, 2, 3, 4].map((i) => (
          <Skeleton key={i} data-testid="transfer-skeleton" className="h-10 w-full" />
        ))}
      </div>
    )
  } else if (transfers.isError) {
    body = <ErrorAlert error={transfers.error} />
  } else if (transfers.data.items.length === 0) {
    body = <p className="text-muted-foreground">Todavía no hiciste transferencias.</p>
  } else {
    const { items, totalPages } = transfers.data
    body = (
      <>
        <ul data-testid="transfer-cards" className="space-y-3 md:hidden">
          {items.map((t) => (
            <TransferCard key={t.id} transfer={t} />
          ))}
        </ul>
        <div className="hidden md:block">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Fecha</TableHead>
                <TableHead>Cuentas</TableHead>
                <TableHead className="text-right">Monto</TableHead>
                <TableHead>Estado</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {items.map((t) => (
                <TransferRow key={t.id} transfer={t} />
              ))}
            </TableBody>
          </Table>
        </div>
        <Pagination page={transfers.data.page} totalPages={totalPages} onPage={setPage} />
      </>
    )
  }

  return (
    <section className="space-y-4">
      <h2 className="text-2xl font-semibold text-primary">Mis transferencias</h2>
      {body}
    </section>
  )
}
