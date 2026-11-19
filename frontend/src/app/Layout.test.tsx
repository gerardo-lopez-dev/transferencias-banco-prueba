import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { clientSession, getSessionHandler, operatorSession, url } from '../test/handlers'
import { renderApp } from '../test/renderApp'
import { renderWithProviders } from '../test/renderWithProviders'
import { server } from '../test/server'
import { Layout, NotFound } from './Layout'

const routes = [
  {
    element: <Layout />,
    children: [
      { path: '/cuentas', element: <p>Pantalla cuentas</p> },
      { path: '/transferir', element: <p>Pantalla transferir</p> },
    ],
  },
  { path: '/login', element: <h1>Ingresar</h1> },
]

describe('Layout', () => {
  it('renders the app title and the username once the session is known', async () => {
    server.use(getSessionHandler(clientSession))
    renderWithProviders(<Layout />)
    expect(screen.getByText('Banco Prueba')).toBeInTheDocument()
    expect(await screen.findByText('cliente1')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Cerrar sesión' })).toBeInTheDocument()
  })

  it('renders the Spanish 404 page', () => {
    renderWithProviders(<NotFound />)
    expect(screen.getByText('Página no encontrada')).toBeInTheDocument()
  })
})

describe('Layout mobile menu', () => {
  async function openMenu(user: ReturnType<typeof userEvent.setup>) {
    await user.click(await screen.findByRole('button', { name: 'Abrir menú' }))
    return screen.findByRole('menu')
  }

  it('shows the five links, the username and logout to a CLIENTE', async () => {
    server.use(getSessionHandler(clientSession))
    const user = userEvent.setup()
    renderApp(routes, '/cuentas')

    const menu = await openMenu(user)

    const items = Array.from(menu.querySelectorAll('[role="menuitem"]')).map((el) => el.textContent)
    expect(items).toEqual([
      'Mis cuentas',
      'Transferir',
      'Mis transferencias',
      'Avisos',
      'Reclamos',
      'Cerrar sesión',
    ])
    expect(menu).toHaveTextContent('cliente1')
  })

  it('navigates when a link is chosen', async () => {
    server.use(getSessionHandler(clientSession))
    const user = userEvent.setup()
    const { router } = renderApp(routes, '/cuentas')

    await openMenu(user)
    await user.click(screen.getByRole('menuitem', { name: 'Transferir' }))

    expect(router.state.location.pathname).toBe('/transferir')
    expect(await screen.findByText('Pantalla transferir')).toBeInTheDocument()
  })

  it('logs out from the menu: calls DELETE /bff/session and goes to /login', async () => {
    let deletes = 0
    server.use(
      getSessionHandler(clientSession),
      http.delete(url('/bff/session'), () => {
        deletes += 1
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    const { router } = renderApp(routes, '/cuentas')

    await openMenu(user)
    await user.click(screen.getByRole('menuitem', { name: 'Cerrar sesión' }))

    expect(await screen.findByRole('heading', { name: 'Ingresar' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    expect(deletes).toBe(1)
  })

  it('has no client links for an OPERADOR', async () => {
    server.use(getSessionHandler(operatorSession))
    const user = userEvent.setup()
    renderApp(routes, '/cuentas')

    const menu = await openMenu(user)

    expect(screen.queryByRole('menuitem', { name: 'Transferir' })).not.toBeInTheDocument()
    expect(menu).toHaveTextContent(operatorSession.username)
    expect(screen.getByRole('menuitem', { name: 'Cerrar sesión' })).toBeInTheDocument()
  })
})
