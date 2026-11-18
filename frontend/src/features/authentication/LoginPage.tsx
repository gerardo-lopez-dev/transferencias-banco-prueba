import { zodResolver } from '@hookform/resolvers/zod'
import { Alert, Button, Container, Paper, PasswordInput, Stack, TextInput, Title } from '@mantine/core'
import { useForm } from 'react-hook-form'
import { useNavigate } from 'react-router'
import { z } from 'zod'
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
    <Container size="xs" py="xl">
      <Paper withBorder shadow="sm" p="lg" radius="md">
        <form onSubmit={(event) => void handleSubmit(onSubmit)(event)} noValidate>
          <Stack>
            <Title order={2}>Ingresar</Title>
            {login.isError && (
              <Alert color="red" role="alert">
                {messageFor(login.error)}
              </Alert>
            )}
            <TextInput
              label="Usuario"
              autoComplete="username"
              error={errors.username?.message}
              {...register('username')}
            />
            <PasswordInput
              label="Contraseña"
              autoComplete="current-password"
              error={errors.password?.message}
              {...register('password')}
            />
            <Button type="submit" loading={login.isPending} disabled={login.isPending}>
              Ingresar
            </Button>
          </Stack>
        </form>
      </Paper>
    </Container>
  )
}
