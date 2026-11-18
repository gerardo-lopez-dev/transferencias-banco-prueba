import { Loader2 } from 'lucide-react'

/** Full-screen loading indicator for route guards. */
export function FullScreenSpinner() {
  return (
    <div className="flex h-screen items-center justify-center">
      <Loader2 className="size-8 animate-spin text-primary" role="status" aria-label="Cargando" />
    </div>
  )
}
