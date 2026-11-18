import { AppShell, Button, Container, Group, Text, Title } from '@mantine/core'
import { notifications } from '@mantine/notifications'
import { Outlet, useNavigate } from 'react-router'
import { useLogout } from '../features/authentication/useLogout'
import { useSession } from '../features/authentication/useSession'
import { messageFor } from '../shared/errors'

export function Layout() {
  const navigate = useNavigate()
  const { data: session } = useSession()
  const logout = useLogout()

  const onLogout = () => {
    logout.mutate(undefined, {
      onSuccess: () => {
        void navigate('/login', { replace: true })
      },
      onError: (error) => {
        notifications.show({ color: 'red', message: messageFor(error) })
      },
    })
  }

  return (
    <AppShell header={{ height: 60 }} padding="md">
      <AppShell.Header p="md">
        <Group justify="space-between" wrap="nowrap">
          <Title order={3}>Banco Prueba</Title>
          {session && (
            <Group gap="sm" wrap="nowrap">
              <Text>{session.username}</Text>
              <Button variant="default" size="xs" onClick={onLogout} loading={logout.isPending}>
                Cerrar sesión
              </Button>
            </Group>
          )}
        </Group>
      </AppShell.Header>
      <AppShell.Main>
        <Container>
          <Outlet />
        </Container>
      </AppShell.Main>
    </AppShell>
  )
}

export function NotFound() {
  return (
    <Container py="xl">
      <Title order={2}>Página no encontrada</Title>
      <Text>La página que buscás no existe.</Text>
    </Container>
  )
}
