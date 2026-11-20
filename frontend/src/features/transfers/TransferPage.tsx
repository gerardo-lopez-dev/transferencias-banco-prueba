import { zodResolver } from '@hookform/resolvers/zod'
import { CheckCircle2, Loader2 } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Controller, useForm, useWatch } from 'react-hook-form'
import { Link, useSearchParams } from 'react-router'
import { z } from 'zod'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader } from '@/components/ui/card'
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { ApiError } from '../../api/client'
import { hasSpecificMessage, isUncertainOutcome, messageFor, transferErrorMessage } from '../../shared/errors'
import { DAILY_LIMIT, formatMoney, formatRate, normalizeAmount } from '../../shared/money'
import { useAccounts, type Account } from '../accounts/api'
import { useQuoteTransfer, useTransfer, type TransferAttempt, type TransferQuote } from './api'
import { arrivedLabel } from './view'

interface FormValues {
  sourceAccountId: string
  destinationAccountNumber: string
  amount: string
  description: string
}

/** Builds the form schema; the amount rule depends on the currency of the selected source account. */
function buildSchema(accounts: readonly Account[]) {
  return z
    .object({
      sourceAccountId: z.string().min(1, 'Elegí la cuenta de origen'),
      destinationAccountNumber: z
        .string()
        .trim()
        .regex(/^\d{8,20}$/, 'Ingresá el número de cuenta de destino (de 8 a 20 dígitos)'),
      amount: z.string().min(1, 'Ingresá el monto'),
      description: z.string().max(140, 'La descripción no puede superar los 140 caracteres'),
    })
    .superRefine((values, ctx) => {
      const source = accounts.find((a) => a.id === values.sourceAccountId)
      if (!source || values.amount.length === 0) return
      if (normalizeAmount(values.amount, source.currency) === null) {
        ctx.addIssue({
          code: 'custom',
          path: ['amount'],
          message:
            source.currency === 'PYG'
              ? 'Ingresá un monto en guaraníes, sin decimales y mayor a cero'
              : 'Ingresá un monto en dólares, con hasta 2 decimales y mayor a cero',
        })
      }
    })
}

const accountLabel = (a: Account) => `${a.maskedNumber} · ${a.currency} · ${formatMoney(a.balance, a.currency)}`

function ErrorAlert({ error }: { error: unknown }) {
  const apiError = error instanceof ApiError ? error : undefined
  const uncertain = isUncertainOutcome(error)
  return (
    <Alert variant="destructive">
      <AlertDescription>
        <p>{transferErrorMessage(error)}</p>
        {!uncertain && apiError?.transferId && (
          <p className="text-xs text-muted-foreground">Referencia: {apiError.transferId}</p>
        )}
        {!uncertain && apiError?.correlationId && !hasSpecificMessage(error) && (
          <p className="text-xs">Código de seguimiento: {apiError.correlationId}</p>
        )}
      </AlertDescription>
    </Alert>
  )
}

interface Summary {
  readonly source: Account
  readonly quote: TransferQuote
  readonly amount: string
  readonly description: string
  readonly body: TransferAttempt['body']
}

function TransferForm({ accounts }: { accounts: readonly Account[] }) {
  const [searchParams] = useSearchParams()
  const activeAccounts = accounts.filter((a) => a.status === 'ACTIVE')
  const preselected = activeAccounts.find((a) => a.id === searchParams.get('from'))
  const schema = useMemo(() => buildSchema(accounts), [accounts])
  const transfer = useTransfer()
  const quoteRequest = useQuoteTransfer()
  // The mutation keeps the last attempt (`transfer.variables`: key + body), so «Reintentar» resends exactly the same request.
  const attempt = transfer.variables
  const [summary, setSummary] = useState<Summary | null>(null)
  const [confirming, setConfirming] = useState(false)

  const {
    register,
    control,
    handleSubmit,
    reset,
    trigger,
    getValues,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      sourceAccountId: preselected?.id ?? '',
      destinationAccountNumber: '',
      amount: '',
      description: '',
    },
  })

  const sourceId = useWatch({ control, name: 'sourceAccountId' })
  const selectedSource = activeAccounts.find((a) => a.id === sourceId)

  const onContinue = (values: FormValues) => {
    const source = activeAccounts.find((a) => a.id === values.sourceAccountId)
    if (!source) return
    const amount = normalizeAmount(values.amount, source.currency)
    if (amount === null) return
    const destination = values.destinationAccountNumber.trim()
    const description = values.description.trim()
    const body: TransferAttempt['body'] = {
      sourceAccountId: source.id,
      destinationAccountNumber: destination,
      amount,
      ...(description ? { description } : {}),
    }
    // The confirmation opens only with the quote in hand; a failed quote shows its message instead.
    quoteRequest.mutate(
      { sourceAccountId: source.id, destinationAccountNumber: destination, amount },
      {
        onSuccess: (quote) => {
          setSummary({ source, quote, amount, description, body })
          setConfirming(true)
        },
      },
    )
  }

  const confirm = () => {
    if (!summary || transfer.isPending) return
    setConfirming(false)
    const previous = attempt
    // Same data after an uncertain outcome is the same attempt: keep the key so it cannot debit twice.
    const sameAttempt =
      previous !== undefined &&
      transfer.isError &&
      isUncertainOutcome(transfer.error) &&
      JSON.stringify(previous.body) === JSON.stringify(summary.body)
    transfer.mutate(sameAttempt ? previous : { key: crypto.randomUUID(), body: summary.body })
  }

  const newTransfer = () => {
    transfer.reset()
    setSummary(null)
    reset({
      sourceAccountId: preselected?.id ?? '',
      destinationAccountNumber: '',
      amount: '',
      description: '',
    })
  }

  if (transfer.isSuccess) {
    const done = transfer.data
    const arrived = arrivedLabel(done)
    return (
      <Card>
        <CardHeader className="flex flex-row items-center gap-2">
          <CheckCircle2 className="size-5 text-primary" aria-hidden="true" />
          <h3 className="text-lg font-semibold">Transferencia realizada</h3>
        </CardHeader>
        <CardContent className="space-y-4">
          <p className="text-2xl font-semibold tabular-nums">{formatMoney(done.amount, done.currency)}</p>
          {arrived && <p className="text-base">{arrived}</p>}
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
            <dt className="text-muted-foreground">Origen</dt>
            <dd className="font-mono">{done.sourceMaskedNumber}</dd>
            <dt className="text-muted-foreground">Destino</dt>
            <dd className="font-mono">{done.destinationMaskedNumber}</dd>
            {done.description && (
              <>
                <dt className="text-muted-foreground">Descripción</dt>
                <dd>{done.description}</dd>
              </>
            )}
          </dl>
          <div className="flex flex-wrap gap-2">
            <Button asChild>
              <Link to={`/cuentas/${attempt?.body.sourceAccountId ?? ''}`}>Ver movimientos</Link>
            </Button>
            <Button asChild variant="outline">
              <Link to="/transferencias">Ver mis transferencias</Link>
            </Button>
            <Button variant="outline" onClick={newTransfer}>
              Nueva transferencia
            </Button>
          </div>
        </CardContent>
      </Card>
    )
  }

  const uncertain = transfer.isError && isUncertainOutcome(transfer.error)

  return (
    <Card>
      <CardContent>
        <form onSubmit={(event) => void handleSubmit(onContinue)(event)} noValidate>
          <FieldGroup>
            {quoteRequest.isError && (
              <Alert variant="destructive">
                <AlertDescription>
                  <p>{messageFor(quoteRequest.error)}</p>
                </AlertDescription>
              </Alert>
            )}
            {transfer.isError && <ErrorAlert error={transfer.error} />}
            <Field data-invalid={errors.sourceAccountId ? true : undefined}>
              <FieldLabel htmlFor="source">Cuenta de origen</FieldLabel>
              <Controller
                control={control}
                name="sourceAccountId"
                render={({ field }) => (
                  <Select
                    value={field.value}
                    onValueChange={(value) => {
                      field.onChange(value)
                      if (getValues('amount')) void trigger('amount')
                    }}
                  >
                    <SelectTrigger id="source" className="w-full" aria-invalid={errors.sourceAccountId ? true : undefined}>
                      <SelectValue placeholder="Elegí una cuenta" />
                    </SelectTrigger>
                    <SelectContent>
                      {activeAccounts.map((a) => (
                        <SelectItem key={a.id} value={a.id}>
                          {accountLabel(a)}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                )}
              />
              <FieldError errors={[errors.sourceAccountId]} />
            </Field>
            <Field data-invalid={errors.destinationAccountNumber ? true : undefined}>
              <FieldLabel htmlFor="destination">Número de cuenta de destino</FieldLabel>
              <Input
                id="destination"
                inputMode="numeric"
                autoComplete="off"
                aria-invalid={errors.destinationAccountNumber ? true : undefined}
                {...register('destinationAccountNumber')}
              />
              <FieldError errors={[errors.destinationAccountNumber]} />
            </Field>
            <Field data-invalid={errors.amount ? true : undefined}>
              <FieldLabel htmlFor="amount">Monto</FieldLabel>
              <Input
                id="amount"
                inputMode="decimal"
                autoComplete="off"
                aria-invalid={errors.amount ? true : undefined}
                {...register('amount')}
              />
              {selectedSource && (
                <FieldDescription>
                  Límite diario: {formatMoney(DAILY_LIMIT[selectedSource.currency], selectedSource.currency)}
                </FieldDescription>
              )}
              <FieldError errors={[errors.amount]} />
            </Field>
            <Field data-invalid={errors.description ? true : undefined}>
              <FieldLabel htmlFor="description">Descripción (opcional)</FieldLabel>
              <Input
                id="description"
                autoComplete="off"
                aria-invalid={errors.description ? true : undefined}
                {...register('description')}
              />
              <FieldError errors={[errors.description]} />
            </Field>
            <div className="flex flex-wrap gap-2">
              <Button type="submit" disabled={transfer.isPending || quoteRequest.isPending}>
                {(transfer.isPending || quoteRequest.isPending) && <Loader2 className="animate-spin" aria-hidden="true" />}
                Continuar
              </Button>
              {uncertain && attempt && (
                <Button
                  type="button"
                  variant="outline"
                  disabled={transfer.isPending}
                  onClick={() => transfer.mutate(attempt)}
                >
                  Reintentar
                </Button>
              )}
            </div>
          </FieldGroup>
        </form>
        {transfer.isPending && (
          <p className="mt-4 flex items-center gap-2 text-sm text-muted-foreground" role="status">
            <Loader2 className="size-4 animate-spin" aria-hidden="true" />
            Enviando la transferencia…
          </p>
        )}
      </CardContent>

      <AlertDialog open={confirming} onOpenChange={setConfirming}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Confirmá la transferencia</AlertDialogTitle>
            <AlertDialogDescription>Revisá los datos antes de enviar.</AlertDialogDescription>
          </AlertDialogHeader>
          {summary && (
            <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
              <dt className="text-muted-foreground">Origen</dt>
              <dd className="font-mono">{summary.source.maskedNumber}</dd>
              <dt className="text-muted-foreground">Destino</dt>
              <dd className="font-mono">
                {summary.quote.destinationMaskedNumber} · {summary.quote.destinationCurrency}
              </dd>
              <dt className="text-muted-foreground">Monto</dt>
              <dd className="font-semibold">{formatMoney(summary.amount, summary.source.currency)}</dd>
              {summary.quote.exchangeRate !== null && (
                <>
                  <dt className="text-muted-foreground">Recibe</dt>
                  <dd>
                    Llegan aprox. {formatMoney(summary.quote.creditedAmount, summary.quote.destinationCurrency)} (tipo{' '}
                    {formatRate(summary.quote.exchangeRate)})
                  </dd>
                </>
              )}
              {summary.description && (
                <>
                  <dt className="text-muted-foreground">Descripción</dt>
                  <dd>{summary.description}</dd>
                </>
              )}
            </dl>
          )}
          <AlertDialogFooter>
            <AlertDialogCancel>Volver</AlertDialogCancel>
            <AlertDialogAction onClick={confirm}>Confirmar</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </Card>
  )
}

export function TransferPage() {
  const accounts = useAccounts()

  let body
  if (accounts.isPending) {
    body = <Skeleton className="h-96 w-full" aria-busy="true" aria-label="Cargando cuentas" />
  } else if (accounts.isError) {
    body = (
      <Alert variant="destructive">
        <AlertDescription>
          <p>{messageFor(accounts.error)}</p>
        </AlertDescription>
      </Alert>
    )
  } else {
    body = <TransferForm accounts={accounts.data} />
  }

  return (
    <section className="max-w-xl space-y-4">
      <h2 className="text-2xl font-semibold text-primary">Transferir</h2>
      {body}
    </section>
  )
}
