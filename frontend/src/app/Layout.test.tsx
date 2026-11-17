import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { renderWithProviders } from '../test/renderWithProviders'
import { Layout, NotFound } from './Layout'

describe('Layout', () => {
  it('renders the app title and placeholder', () => {
    renderWithProviders(<Layout />)
    expect(screen.getByText('Banco Prueba')).toBeInTheDocument()
    expect(screen.getByText('Banca digital')).toBeInTheDocument()
  })

  it('renders the Spanish 404 page', () => {
    renderWithProviders(<NotFound />)
    expect(screen.getByText('Página no encontrada')).toBeInTheDocument()
  })
})
