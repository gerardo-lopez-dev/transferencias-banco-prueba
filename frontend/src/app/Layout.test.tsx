import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { clientSession, getSessionHandler } from '../test/handlers'
import { renderWithProviders } from '../test/renderWithProviders'
import { server } from '../test/server'
import { Layout, NotFound } from './Layout'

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
