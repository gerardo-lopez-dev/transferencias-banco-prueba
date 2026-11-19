import { zodResolver } from '@hookform/resolvers/zod'
import { Landmark, Loader2 } from 'lucide-react'
import { useForm } from 'react-hook-form'
import { useNavigate } from 'react-router'
import { z } from 'zod'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader } from '@/components/ui/card'
import { Field, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { ApiError } from '../../api/client'
import { messageFor } from '../../shared/errors'
import { homePathFor } from './roles'
import { useLogin } from './useLogin'

// Limits mirror LoginRequest in app/api/bff.openapi.yaml.
const loginFormSchema = z.object({
  username: z.string().min(1, 'Ingresá tu usuario').max(50, 'El usuario no puede superar los 50 caracteres'),
  password: z
    .string()
    .min(1, 'Ingresá tu contraseña')
    .max(128, 'La contraseña no puede superar los 128 caracteres'),
})

type LoginFormValues = z.infer<typeof loginFormSchema>

export function LoginPage() {
  const navigate = useNavigate()
  const login = useLogin()
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<LoginFormValues>({
    resolver: zodResolver(loginFormSchema),
    defaultValues: { username: '', password: '' },
  })

  const onSubmit = (values: LoginFormValues) => {
    if (login.isPending) return
    login.mutate(values, {
      onSuccess: (session) => {
        void navigate(homePathFor(session.role), { replace: true })
      },
    })
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-secondary px-4 py-12">
      <Card className="w-full max-w-sm">
        <CardHeader>
          <div className="flex items-center gap-2 text-primary">
            <Landmark className="size-5" aria-hidden="true" />
            <span className="font-semibold">Banco Prueba</span>
          </div>
          <h2 className="text-2xl leading-none font-semibold">Ingresar</h2>
        </CardHeader>
        <CardContent>
          <form onSubmit={(event) => void handleSubmit(onSubmit)(event)} noValidate>
            <FieldGroup>
              {login.isError && (
                <Alert variant="destructive">
                  <AlertDescription>
                    <p>{messageFor(login.error)}</p>
                    {login.error instanceof ApiError && login.error.code === 'INVALID_CREDENTIALS' && (
                      <p className="text-xs">
                        Si fallaste varias veces, esperá unos minutos antes de volver a intentar.
                      </p>
                    )}
                  </AlertDescription>
                </Alert>
              )}
              <Field data-invalid={errors.username ? true : undefined}>
                <FieldLabel htmlFor="username">Usuario</FieldLabel>
                <Input
                  id="username"
                  autoComplete="username"
                  aria-invalid={errors.username ? true : undefined}
                  {...register('username')}
                />
                <FieldError errors={[errors.username]} />
              </Field>
              <Field data-invalid={errors.password ? true : undefined}>
                <FieldLabel htmlFor="password">Contraseña</FieldLabel>
                <Input
                  id="password"
                  type="password"
                  autoComplete="current-password"
                  aria-invalid={errors.password ? true : undefined}
                  {...register('password')}
                />
                <FieldError errors={[errors.password]} />
              </Field>
              <Button type="submit" className="w-full" disabled={login.isPending}>
                {login.isPending && <Loader2 className="animate-spin" aria-hidden="true" />}
                Ingresar
              </Button>
            </FieldGroup>
          </form>
        </CardContent>
      </Card>
    </div>
  )
}
