import { AppShell, Container, Text, Title } from '@mantine/core'

export function Layout() {
  return (
    <AppShell header={{ height: 60 }} padding="md">
      <AppShell.Header p="md">
        <Title order={3}>Banco Prueba</Title>
      </AppShell.Header>
      <AppShell.Main>
        <Container>
          <Text>Banca digital</Text>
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
