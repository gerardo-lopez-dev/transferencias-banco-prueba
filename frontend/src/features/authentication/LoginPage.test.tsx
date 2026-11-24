import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse, delay } from 'msw'
import { Route, Routes } from 'react-router'
import { describe, expect, it } from 'vitest'
import { clientSession, operatorSession, problem, url } from '../../test/handlers'
import { renderWithProviders } from '../../test/renderWithProviders'
import { server } from '../../test/server'
import { LoginPage } from './LoginPage'
import { useSession } from './useSession'

function Accounts() {
  const { data } = useSession()
  return (
    <div>
      <h1>Mis cuentas</h1>
      <span>{data?.username}</span>
    </div>
  )
}

function renderLogin() {
  return renderWithProviders(
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/cuentas" element={<Accounts />} />
      <Route path="/operaciones" element={<h1>Operaciones</h1>} />
    </Routes>,
    { route: '/login' },
  )
}

/** Registers a POST /bff/session handler that records every request body. */
function recordLogins(respond: () => Response | Promise<Response>) {
  const bodies: unknown[] = []
  server.use(
    http.post(url('/bff/session'), async ({ request }) => {
      bodies.push(await request.json())
      return respond()
    }),
  )
  return bodies
}

async function fillAndSubmit(user: ReturnType<typeof userEvent.setup>, username: string, password: string) {
  await user.type(screen.getByLabelText('Usuario'), username)
  await user.type(screen.getByLabelText('Contraseña'), password)
  await user.click(screen.getByRole('button', { name: 'Ingresar' }))
}

describe('LoginPage', () => {
  it('logs in a client end to end against the mocked BFF', async () => {
    const bodies = recordLogins(() => HttpResponse.json(clientSession))
    const user = userEvent.setup()
    renderLogin()

    await fillAndSubmit(user, 'cliente1', 'Cliente1!2026')

    expect(await screen.findByRole('heading', { name: 'Mis cuentas' })).toBeInTheDocument()
    expect(screen.getByText('cliente1')).toBeInTheDocument()
    expect(bodies).toEqual([{ username: 'cliente1', password: 'Cliente1!2026' }])
  })

  it('sends an operator to /operaciones', async () => {
    recordLogins(() => HttpResponse.json(operatorSession))
    const user = userEvent.setup()
    renderLogin()

    await fillAndSubmit(user, 'operador1', 'Operador1!2026')

    expect(await screen.findByRole('heading', { name: 'Operaciones' })).toBeInTheDocument()
  })

  it('validates an empty form without calling the BFF', async () => {
    const bodies = recordLogins(() => HttpResponse.json(clientSession))
    const user = userEvent.setup()
    renderLogin()

    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByText('Ingresá tu usuario')).toBeInTheDocument()
    expect(screen.getByText('Ingresá tu contraseña')).toBeInTheDocument()
    expect(bodies).toHaveLength(0)
  })

  it('validates the maximum lengths without calling the BFF', async () => {
    const bodies = recordLogins(() => HttpResponse.json(clientSession))
    const user = userEvent.setup()
    renderLogin()

    await user.type(screen.getByLabelText('Usuario'), 'u'.repeat(51))
    await user.type(screen.getByLabelText('Contraseña'), 'p'.repeat(129))
    await user.click(screen.getByRole('button', { name: 'Ingresar' }))

    expect(await screen.findByText('El usuario no puede superar los 50 caracteres')).toBeInTheDocument()
    expect(screen.getByText('La contraseña no puede superar los 128 caracteres')).toBeInTheDocument()
    expect(bodies).toHaveLength(0)
  })

  it('shows a clear message on invalid credentials and keeps the username', async () => {
    recordLogins(() => problem(401, 'INVALID_CREDENTIALS', 'Invalid credentials'))
    const user = userEvent.setup()
    renderLogin()

    await fillAndSubmit(user, 'cliente1', 'wrong')

    expect(await screen.findByText('Usuario o contraseña inválidos')).toBeInTheDocument()
    expect(
      screen.getByText('Si fallaste varias veces, esperá unos minutos antes de volver a intentar.'),
    ).toBeInTheDocument()
    expect(screen.getByLabelText('Usuario')).toHaveValue('cliente1')
    expect(screen.getByRole('button', { name: 'Ingresar' })).toBeEnabled()
  })

  it('shows the wait message on 429 and keeps the username', async () => {
    recordLogins(() => problem(429, 'RATE_LIMITED', 'Too many requests'))
    const user = userEvent.setup()
    renderLogin()

    await fillAndSubmit(user, 'cliente1', 'Cliente1!2026')

    expect(await screen.findByText('Demasiados intentos. Esperá un momento y volvé a probar.')).toBeInTheDocument()
    expect(screen.queryByText(/Si fallaste varias veces/)).not.toBeInTheDocument()
    expect(screen.getByLabelText('Usuario')).toHaveValue('cliente1')
  })

  it('shows the connection message on 503', async () => {
    recordLogins(() => problem(503, 'UPSTREAM_UNAVAILABLE', 'Upstream unavailable'))
    const user = userEvent.setup()
    renderLogin()

    await fillAndSubmit(user, 'cliente1', 'Cliente1!2026')

    expect(
      await screen.findByText('No pudimos conectar con el banco. Intentá de nuevo en unos minutos.'),
    ).toBeInTheDocument()
    expect(screen.getByLabelText('Usuario')).toHaveValue('cliente1')
  })

  it('shows the connection message when the network fails', async () => {
    server.use(http.post(url('/bff/session'), () => HttpResponse.error()))
    const user = userEvent.setup()
    renderLogin()

    await fillAndSubmit(user, 'cliente1', 'Cliente1!2026')

    expect(
      await screen.findByText('No pudimos conectar con el banco. Intentá de nuevo en unos minutos.'),
    ).toBeInTheDocument()
    expect(screen.queryByText(/Si fallaste varias veces/)).not.toBeInTheDocument()
  })

  it('disables the button while pending and sends a single request on a double click', async () => {
    const bodies = recordLogins(async () => {
      await delay(150)
      return HttpResponse.json(clientSession)
    })
    const user = userEvent.setup()
    renderLogin()

    await user.type(screen.getByLabelText('Usuario'), 'cliente1')
    await user.type(screen.getByLabelText('Contraseña'), 'Cliente1!2026')
    const button = screen.getByRole('button', { name: 'Ingresar' })
    await user.click(button)
    await user.click(button)

    await waitFor(() => expect(button).toBeDisabled())
    expect(await screen.findByRole('heading', { name: 'Mis cuentas' })).toBeInTheDocument()
    expect(bodies).toHaveLength(1)
  })
})
