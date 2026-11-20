import { useState } from 'react'
import { toast } from 'sonner'
import { Alert, AlertDescription } from '@/components/ui/alert'
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { Textarea } from '@/components/ui/textarea'
import { ApiError } from '../../api/client'
import { formatDateTime } from '../../shared/dates'
import { messageFor } from '../../shared/errors'
import { formatMoney } from '../../shared/money'
import { ErrorAlert, Pagination, StatusBadge } from '../transfers/parts'
import { creditedLabel, statusNote, transferAmountLabel, usePageParam } from '../transfers/view'
import { useRecentTransfers, useReverseTransfer, type OperatorTransfer } from './api'

const REASON_MAX = 140

function reversalSummary(transfer: OperatorTransfer): string {
  const sent = formatMoney(transfer.amount, transfer.currency)
  const credited = creditedLabel(transfer)
  const accounts = `de ${transfer.sourceMaskedNumber} a ${transfer.destinationMaskedNumber}`
  if (!credited) return `${sent} ${accounts}. Se devuelve el dinero a la cuenta de origen.`
  return `${sent} ${accounts}. Se debitan ${credited} de la cuenta de destino y se devuelven ${sent} a la de origen.`
}

function ReverseDialog({ transfer, onClose }: { transfer: OperatorTransfer | null; onClose: () => void }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState<unknown>(null)
  const reverse = useReverseTransfer()

  const close = () => {
    if (reverse.isPending) return
    setReason('')
    setError(null)
    onClose()
  }

  const confirm = () => {
    if (!transfer) return
    setError(null)
    reverse.mutate(
      { id: transfer.id, reason },
      {
        onSuccess: () => {
          toast.success('Transferencia reversada.')
          setReason('')
          onClose()
        },
        onError: (e) => {
          if (e instanceof ApiError && e.status === 409) {
            toast.warning(messageFor(e))
            setReason('')
            onClose()
          } else {
            setError(e)
          }
        },
      },
    )
  }

  const correlationId = error instanceof ApiError ? error.correlationId : undefined
  return (
    <AlertDialog open={transfer !== null} onOpenChange={(open) => !open && close()}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Reversar transferencia</AlertDialogTitle>
          <AlertDialogDescription>
            {transfer ? reversalSummary(transfer) : ''}
          </AlertDialogDescription>
        </AlertDialogHeader>
        <div className="space-y-2">
          <Label htmlFor="reversal-reason">Motivo (opcional)</Label>
          <Textarea
            id="reversal-reason"
            value={reason}
            maxLength={REASON_MAX}
            disabled={reverse.isPending}
            onChange={(e) => setReason(e.target.value)}
          />
          <p className="text-right text-xs text-muted-foreground">
            {reason.length}/{REASON_MAX}
          </p>
        </div>
        {error !== null && (
          <Alert variant="destructive" role="alert">
            <AlertDescription>
              <p>{messageFor(error)}</p>
              {correlationId && <p className="text-xs">Código de seguimiento: {correlationId}</p>}
            </AlertDescription>
          </Alert>
        )}
        <AlertDialogFooter>
          <AlertDialogCancel disabled={reverse.isPending}>Volver</AlertDialogCancel>
          <Button onClick={confirm} disabled={reverse.isPending}>
            Confirmar reversa
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}

function Row({ transfer, onReverse }: { transfer: OperatorTransfer; onReverse: () => void }) {
  const note = statusNote(transfer)
  return (
    <TableRow data-testid="operation-row">
      <TableCell className="whitespace-nowrap">{formatDateTime(transfer.createdAt)}</TableCell>
      <TableCell>{transfer.customerUsername ?? '—'}</TableCell>
      <TableCell className="font-mono whitespace-nowrap">
        {transfer.sourceMaskedNumber} → {transfer.destinationMaskedNumber}
      </TableCell>
      <TableCell className="text-right whitespace-normal tabular-nums">
        {transferAmountLabel(transfer)}
      </TableCell>
      <TableCell>
        <StatusBadge status={transfer.status} />
        {note && <span className="block text-xs text-muted-foreground">{note}</span>}
      </TableCell>
      <TableCell className="text-right">
        {transfer.reversible && (
          <Button variant="outline" size="sm" onClick={onReverse}>
            Reversar
          </Button>
        )}
      </TableCell>
    </TableRow>
  )
}

function OperationCard({ transfer, onReverse }: { transfer: OperatorTransfer; onReverse: () => void }) {
  const note = statusNote(transfer)
  return (
    <li data-testid="operation-card" className="space-y-2 rounded-lg border bg-card p-4 break-words">
      <div className="flex items-start justify-between gap-2">
        <span className="text-lg font-semibold tabular-nums">{transferAmountLabel(transfer)}</span>
        <StatusBadge status={transfer.status} />
      </div>
      {note && <p className="text-xs text-muted-foreground">{note}</p>}
      <p className="text-sm text-muted-foreground">{formatDateTime(transfer.createdAt)}</p>
      <p className="text-sm">{transfer.customerUsername ?? '—'}</p>
      <p className="font-mono text-sm">
        {transfer.sourceMaskedNumber} → {transfer.destinationMaskedNumber}
      </p>
      {transfer.reversible && (
        <Button variant="outline" className="w-full" onClick={onReverse}>
          Reversar
        </Button>
      )}
    </li>
  )
}

export function OperationsPage() {
  const { page, setPage } = usePageParam()
  const recent = useRecentTransfers(page)
  const [selected, setSelected] = useState<OperatorTransfer | null>(null)

  let body
  if (recent.isPending) {
    body = (
      <div className="space-y-2" aria-busy="true" aria-label="Cargando transferencias">
        {[0, 1, 2, 3, 4].map((i) => (
          <Skeleton key={i} data-testid="operation-skeleton" className="h-10 w-full" />
        ))}
      </div>
    )
  } else if (recent.isError) {
    body = <ErrorAlert error={recent.error} />
  } else if (recent.data.items.length === 0) {
    body = <p className="text-muted-foreground">No hay transferencias en las últimas 24 horas.</p>
  } else {
    body = (
      <>
        <ul data-testid="operation-cards" className="space-y-3 lg:hidden">
          {recent.data.items.map((t) => (
            <OperationCard key={t.id} transfer={t} onReverse={() => setSelected(t)} />
          ))}
        </ul>
        <div className="hidden lg:block">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Fecha</TableHead>
                <TableHead>Cliente</TableHead>
                <TableHead>Origen → Destino</TableHead>
                <TableHead className="text-right">Monto</TableHead>
                <TableHead>Estado</TableHead>
                <TableHead className="text-right">Acción</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {recent.data.items.map((t) => (
                <Row key={t.id} transfer={t} onReverse={() => setSelected(t)} />
              ))}
            </TableBody>
          </Table>
        </div>
        <Pagination page={recent.data.page} totalPages={recent.data.totalPages} onPage={setPage} />
      </>
    )
  }

  return (
    <section className="space-y-4">
      <h2 className="text-2xl font-semibold text-primary">Operaciones</h2>
      <h3 className="text-lg font-medium">Transferencias de las últimas 24 horas</h3>
      {body}
      <ReverseDialog transfer={selected} onClose={() => setSelected(null)} />
    </section>
  )
}
