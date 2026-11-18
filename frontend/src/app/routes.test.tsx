import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useQuery } from '@tanstack/react-query'
import { http, HttpResponse } from 'msw'
import { toast } from 'sonner'
import { afterEach, describe, expect, it } from 'vitest'
import { api } from '../api/client'
import { LoginPage } from '../features/authentication/LoginPage'
import { SESSION_KEY } from '../features/authentication/useSession'
import {
  clientSession,
  getSessionHandler,
  operatorSession,
  problem,
  url,
} from '../test/handlers'
import { renderApp } from '../test/renderApp'
import { server } from '../test/server'
import { routes } from './router'

afterEach(() => toast.dismiss())

describe('role routes', () => {
  it('sends a visitor without a session from /cuentas to /login', async () => {
    server.use(getSessionHandler(null))
    const { router } = renderApp(routes, '/cuentas')
    expect(await screen.findByRole('heading', { name: 'Ingresar' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
  })

  it('sends an operator who opens /cuentas to /operaciones', async () => {
    server.use(getSessionHandler(operatorSession))
    const { router } = renderApp(routes, '/cuentas')
    expect(await screen.findByRole('heading', { name: 'Operaciones' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/operaciones')
  })

  it('sends a client who opens /operaciones to /cuentas', async () => {
    server.use(getSessionHandler(clientSession))
    const { router } = renderApp(routes, '/operaciones')
    expect(await screen.findByRole('heading', { name: 'Mis cuentas' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/cuentas')
  })

  it('redirects / to the screen of the role', async () => {
    server.use(getSessionHandler(clientSession))
    const { router } = renderApp(routes, '/')
    expect(await screen.findByRole('heading', { name: 'Mis cuentas' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/cuentas')
    expect(screen.getByText('cliente1')).toBeInTheDocument()
  })

  it('redirects / to /login without a session', async () => {
    server.use(getSessionHandler(null))
    const { router } = renderApp(routes, '/')
    expect(await screen.findByRole('heading', { name: 'Ingresar' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
  })

  it('logs out: calls DELETE /bff/session and goes back to /login', async () => {
    let deletes = 0
    server.use(
      getSessionHandler(clientSession),
      http.delete(url('/bff/session'), () => {
        deletes += 1
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    const { router, queryClient } = renderApp(routes, '/cuentas')

    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión' }))

    expect(await screen.findByRole('heading', { name: 'Ingresar' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    expect(deletes).toBe(1)
    expect(queryClient.getQueryData(SESSION_KEY)).toBeNull()
  })
})

function Probe() {
  const { data } = useQuery({
    queryKey: ['accounts'],
    queryFn: () => api.get<unknown>('/api/v1/accounts'),
  })
  return <p>{data ? 'loaded' : 'loading'}</p>
}

describe('expired session', () => {
  it('opens the account detail from a card in "Mis cuentas"', async () => {
    const id = 'cccccccc-0000-0000-0000-000000000001'
    const account = { id, maskedNumber: '****1234', currency: 'PYG', balance: '15000000', status: 'ACTIVE' }
    server.use(
      getSessionHandler(clientSession),
      http.get(url('/api/v1/accounts'), () => HttpResponse.json([account])),
      http.get(url(`/api/v1/accounts/${id}`), () => HttpResponse.json(account)),
      http.get(url(`/api/v1/accounts/${id}/entries`), () =>
        HttpResponse.json({ items: [], page: 0, size: 10, totalItems: 0, totalPages: 0 }),
      ),
    )
    const user = userEvent.setup()
    const { router } = renderApp(routes, '/cuentas')

    await user.click(await screen.findByRole('link', { name: 'Ver movimientos de ****1234' }))

    expect(await screen.findByRole('heading', { name: '****1234' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe(`/cuentas/${id}`)
    expect(await screen.findByText('No hay movimientos en este período.')).toBeInTheDocument()
  })

  it('sends an operator who opens an account detail to /operaciones', async () => {
    server.use(getSessionHandler(operatorSession))
    const { router } = renderApp(routes, '/cuentas/cccccccc-0000-0000-0000-000000000001')
    expect(await screen.findByRole('heading', { name: 'Operaciones' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/operaciones')
  })

  it('shows a notice and goes to /login when an /api/* query answers 401', async () => {
    let apiCalls = 0
    server.use(
      http.get(url('/api/v1/accounts'), () => {
        apiCalls += 1
        return problem(401, 'UNAUTHORIZED', 'Token expired')
      }),
    )
    const { router, queryClient } = renderApp(
      [
        { path: '/probe', element: <Probe /> },
        { path: '/login', element: <LoginPage /> },
      ],
      '/probe',
    )
    queryClient.setQueryData(SESSION_KEY, clientSession)

    expect(await screen.findByText('Tu sesión expiró. Volvé a ingresar.')).toBeInTheDocument()
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'))
    expect(queryClient.getQueryData(SESSION_KEY)).toBeNull()
    expect(apiCalls).toBe(1)
  })

  it('does not treat a 401 from /bff/session as an expiry', async () => {
    server.use(getSessionHandler(null))
    renderApp(routes, '/login')
    await screen.findByRole('heading', { name: 'Ingresar' })
    expect(screen.queryByText('Tu sesión expiró. Volvé a ingresar.')).not.toBeInTheDocument()
  })
})
