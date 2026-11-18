import { Alert, AlertDescription } from '@/components/ui/alert'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { ApiError } from '../../api/client'
import { messageFor } from '../../shared/errors'
import type { Transfer } from './api'

type Status = Transfer['status']

const STATUS_LABEL: Record<Status, string> = {
  PENDIENTE: 'Pendiente',
  COMPLETADA: 'Completada',
  RECHAZADA: 'Rechazada',
  REVERSADA: 'Reversada',
}

/** Status badge: green only for success, grey for rejected, outline for reversed (ADR-028). */
export function StatusBadge({ status }: { status: Status }) {
  switch (status) {
    case 'COMPLETADA':
      return <Badge className="bg-success text-success-foreground">{STATUS_LABEL[status]}</Badge>
    case 'RECHAZADA':
      return <Badge variant="secondary">{STATUS_LABEL[status]}</Badge>
    case 'REVERSADA':
      return <Badge variant="outline">{STATUS_LABEL[status]}</Badge>
    case 'PENDIENTE':
      return <Badge variant="outline">{STATUS_LABEL[status]}</Badge>
    default: {
      const unreachable: never = status
      return unreachable
    }
  }
}

export function ErrorAlert({ error }: { error: unknown }) {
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

export function Pagination({
  page,
  totalPages,
  onPage,
}: {
  page: number
  totalPages: number
  onPage: (page: number) => void
}) {
  return (
    <nav aria-label="Paginación" className="flex items-center justify-between gap-2">
      <Button variant="outline" disabled={page <= 0} onClick={() => onPage(page - 1)}>
        Anterior
      </Button>
      <span className="text-sm text-muted-foreground">
        Página {page + 1} de {totalPages}
      </span>
      <Button variant="outline" disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)}>
        Siguiente
      </Button>
    </nav>
  )
}
