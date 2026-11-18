import { zodResolver } from '@hookform/resolvers/zod'
import { ArrowLeftRight, CreditCard, Landmark, Loader2, MessageSquare, ShieldAlert, type LucideIcon } from 'lucide-react'
import { useForm, useWatch } from 'react-hook-form'
import { z } from 'zod'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Textarea } from '@/components/ui/textarea'
import { ErrorAlert } from '../transfers/parts'
import { useClassifyClaim, type ClassifierSource, type ClaimClassification } from './api'

const TEXT_MIN = 10
const TEXT_MAX = 2000

const schema = z.object({
  text: z
    .string()
    .trim()
    .min(TEXT_MIN, `Contanos un poco más: necesitamos al menos ${TEXT_MIN} caracteres`)
    .max(TEXT_MAX, `El texto no puede superar los ${TEXT_MAX} caracteres`),
})
type FormValues = z.infer<typeof schema>

type Category = ClaimClassification['categoria']
type Priority = ClaimClassification['prioridad']

const CATEGORY: Readonly<Record<Category, { label: string; icon: LucideIcon }>> = {
  FRAUDE: { label: 'Fraude', icon: ShieldAlert },
  TRANSFERENCIA: { label: 'Transferencia', icon: ArrowLeftRight },
  TARJETA: { label: 'Tarjeta', icon: CreditCard },
  CUENTA: { label: 'Cuenta', icon: Landmark },
  OTRO: { label: 'Otro', icon: MessageSquare },
}

const SOURCE_TEXT: Readonly<Record<ClassifierSource, string>> = {
  LLM: 'Clasificado con IA',
  RULES: 'Clasificado por reglas (respaldo)',
  SIMULATED: 'Modo simulado (sin clave del LLM)',
}

// Priority is never red: red is reserved for errors (ADR-028).
function PriorityBadge({ priority }: { priority: Priority }) {
  switch (priority) {
    case 'ALTA':
      return <Badge>Prioridad alta</Badge>
    case 'MEDIA':
      return <Badge variant="secondary">Prioridad media</Badge>
    case 'BAJA':
      return <Badge variant="outline">Prioridad baja</Badge>
    default: {
      const unreachable: never = priority
      return unreachable
    }
  }
}

function Result({
  classification,
  source,
  onReset,
}: {
  classification: ClaimClassification
  source: ClassifierSource
  onReset: () => void
}) {
  const { label, icon: Icon } = CATEGORY[classification.categoria]
  return (
    <Card>
      <CardHeader>
        <CardTitle>Resultado</CardTitle>
        <CardDescription>{SOURCE_TEXT[source]}</CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="flex flex-wrap items-center gap-2">
          <Badge variant="outline" className="gap-1">
            <Icon aria-hidden="true" />
            {label}
          </Badge>
          <PriorityBadge priority={classification.prioridad} />
        </div>
        <p>{classification.resumen}</p>
        <Button variant="outline" onClick={onReset}>
          Nuevo reclamo
        </Button>
      </CardContent>
    </Card>
  )
}

export function ClaimAssistantPage() {
  const classify = useClassifyClaim()
  const {
    register,
    handleSubmit,
    reset,
    control,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(schema), defaultValues: { text: '' } })
  const text = useWatch({ control, name: 'text' })

  const onSubmit = (values: FormValues) => classify.mutate(values.text)
  const onReset = () => {
    classify.reset()
    reset()
  }

  return (
    <section className="space-y-4">
      <h2 className="text-2xl font-semibold text-primary">Reclamos</h2>
      {classify.isSuccess ? (
        <Result classification={classify.data.classification} source={classify.data.source} onReset={onReset} />
      ) : (
        <Card>
          <CardHeader>
            <CardTitle>Asistente de reclamos</CardTitle>
          </CardHeader>
          <CardContent>
            <form onSubmit={(e) => void handleSubmit(onSubmit)(e)} noValidate>
              <FieldGroup>
                <Field data-invalid={errors.text ? true : undefined}>
                  <FieldLabel htmlFor="claim-text">Contanos qué pasó</FieldLabel>
                  <Textarea
                    id="claim-text"
                    rows={6}
                    disabled={classify.isPending}
                    aria-invalid={errors.text ? true : undefined}
                    {...register('text')}
                  />
                  <div className="flex items-start justify-between gap-2">
                    <FieldDescription>
                      Antes del análisis ocultamos automáticamente documentos, números de cuenta o tarjeta, correos y
                      teléfonos.
                    </FieldDescription>
                    <span className="shrink-0 text-xs text-muted-foreground">
                      {text.length}/{TEXT_MAX}
                    </span>
                  </div>
                  <FieldError errors={[errors.text]} />
                </Field>
                {classify.isError && <ErrorAlert error={classify.error} />}
                <Button type="submit" disabled={classify.isPending} className="self-start">
                  {classify.isPending && <Loader2 className="animate-spin" aria-hidden="true" />}
                  Clasificar
                </Button>
              </FieldGroup>
            </form>
          </CardContent>
        </Card>
      )}
    </section>
  )
}
