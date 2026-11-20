import { ArrowLeft } from 'lucide-react'
import { Link, useParams } from 'react-router'
import { Card, CardContent, CardHeader } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { ApiError } from '../../api/client'
import { formatDateTime } from '../../shared/dates'
import { messageForRejection } from '../../shared/errors'
import { formatMoney } from '../../shared/money'
import { useTransferDetail } from './api'
import { ErrorAlert, StatusBadge } from './parts'
import { creditedLabel, rateLabel } from './view'

function BackLink() {
  return (
    <Link
      to="/transferencias"
      className="inline-flex items-center gap-1 text-sm text-primary underline-offset-4 hover:underline"
    >
      <ArrowLeft className="size-4" aria-hidden="true" />
      Mis transferencias
    </Link>
  )
}

export function TransferDetailPage() {
  const { id = '' } = useParams()
  const transfer = useTransferDetail(id)

  if (transfer.isPending) {
    return (
      <section className="space-y-4" aria-busy="true" aria-label="Cargando transferencia">
        <Skeleton className="h-8 w-64" />
        <Skeleton className="h-40 w-full" />
      </section>
    )
  }

  if (transfer.isError) {
    const notFound = transfer.error instanceof ApiError && transfer.error.status === 404
    return (
      <section className="space-y-4">
        <BackLink />
        {notFound ? (
          <p className="text-muted-foreground">No encontramos la transferencia.</p>
        ) : (
          <ErrorAlert error={transfer.error} />
        )}
      </section>
    )
  }

  const t = transfer.data
  const credited = creditedLabel(t)
  const rate = rateLabel(t)
  return (
    <section className="space-y-4">
      <BackLink />
      <Card>
        <CardHeader className="flex flex-row items-center justify-between gap-2">
          <h2 className="text-2xl font-semibold tabular-nums text-primary">{formatMoney(t.amount, t.currency)}</h2>
          <StatusBadge status={t.status} />
        </CardHeader>
        <CardContent>
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
            <dt className="text-muted-foreground">Moneda</dt>
            <dd>{t.currency}</dd>
            {credited && (
              <>
                <dt className="text-muted-foreground">Monto acreditado</dt>
                <dd className="tabular-nums">{credited}</dd>
              </>
            )}
            {rate && (
              <>
                <dt className="text-muted-foreground">Tipo de cambio</dt>
                <dd>{rate}</dd>
              </>
            )}
            <dt className="text-muted-foreground">Origen</dt>
            <dd className="font-mono">{t.sourceMaskedNumber}</dd>
            <dt className="text-muted-foreground">Destino</dt>
            <dd className="font-mono">{t.destinationMaskedNumber}</dd>
            {t.description && (
              <>
                <dt className="text-muted-foreground">Descripción</dt>
                <dd>{t.description}</dd>
              </>
            )}
            <dt className="text-muted-foreground">Creada</dt>
            <dd>{formatDateTime(t.createdAt)}</dd>
            {t.completedAt && (
              <>
                <dt className="text-muted-foreground">Completada</dt>
                <dd>{formatDateTime(t.completedAt)}</dd>
              </>
            )}
            {t.reversedAt && (
              <>
                <dt className="text-muted-foreground">Reversada</dt>
                <dd>{formatDateTime(t.reversedAt)}</dd>
              </>
            )}
            {t.reversedBy && (
              <>
                <dt className="text-muted-foreground">Reversada por</dt>
                <dd>{t.reversedBy}</dd>
              </>
            )}
            {t.rejectionReason && (
              <>
                <dt className="text-muted-foreground">Motivo del rechazo</dt>
                <dd>{messageForRejection(t.rejectionReason)}</dd>
              </>
            )}
          </dl>
        </CardContent>
      </Card>
    </section>
  )
}
