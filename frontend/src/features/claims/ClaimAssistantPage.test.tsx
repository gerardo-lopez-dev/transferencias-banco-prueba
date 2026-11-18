import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { renderApp } from '../../test/renderApp'
import { server } from '../../test/server'
import { url } from '../../test/handlers'
import { ClaimAssistantPage } from './ClaimAssistantPage'

const FRAUD = { categoria: 'FRAUDE', prioridad: 'ALTA', resumen: 'Cargo no reconocido en la tarjeta.' }
const TEXT = 'Me cobraron una compra que no hice con mi tarjeta'

function mockClassify(source: string | null, body: typeof FRAUD = FRAUD) {
  const bodies: unknown[] = []
  server.use(
    http.post(url('/api/v1/claims/classify'), async ({ request }) => {
      bodies.push(await request.json())
      return HttpResponse.json(body, source ? { headers: { 'X-Classifier-Source': source } } : {})
    }),
  )
  return bodies
}

const render = () => renderApp([{ path: '/reclamos', element: <ClaimAssistantPage /> }], '/reclamos')

async function submit(text = TEXT) {
  await userEvent.type(screen.getByLabelText('Contanos qué pasó'), text)
  await userEvent.click(screen.getByRole('button', { name: 'Clasificar' }))
}

describe('ClaimAssistantPage', () => {
  it('sends {text} and shows category, priority, summary and the simulated source', async () => {
    const bodies = mockClassify('SIMULATED')
    render()
    expect(
      screen.getByText(/Antes del análisis ocultamos automáticamente documentos, números de cuenta o tarjeta/),
    ).toBeInTheDocument()
    await submit()
    expect(await screen.findByText('Fraude')).toBeInTheDocument()
    expect(screen.getByText('Prioridad alta')).toBeInTheDocument()
    expect(screen.getByText(FRAUD.resumen)).toBeInTheDocument()
    expect(screen.getByText('Modo simulado (sin clave del LLM)')).toBeInTheDocument()
    expect(bodies).toEqual([{ text: TEXT }])
  })

  it('shows the rules text when the source is RULES or missing', async () => {
    mockClassify('RULES', { categoria: 'OTRO', prioridad: 'BAJA', resumen: 'Consulta general.' })
    render()
    await submit()
    expect(await screen.findByText('Clasificado por reglas (respaldo)')).toBeInTheDocument()
    expect(screen.getByText('Otro')).toBeInTheDocument()
    expect(screen.getByText('Prioridad baja')).toBeInTheDocument()
  })

  it('shows the AI text for LLM and "Nuevo reclamo" resets the form', async () => {
    mockClassify('LLM')
    render()
    await submit()
    expect(await screen.findByText('Clasificado con IA')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Nuevo reclamo' }))
    expect(await screen.findByLabelText('Contanos qué pasó')).toHaveValue('')
  })

  it('blocks a short text without calling the API', async () => {
    const bodies = mockClassify('LLM')
    render()
    await submit('corto')
    expect(await screen.findByText(/al menos 10 caracteres/)).toBeInTheDocument()
    expect(bodies).toEqual([])
  })

  it('shows the error on a network failure and allows retrying', async () => {
    server.use(http.post(url('/api/v1/claims/classify'), () => HttpResponse.error()))
    render()
    await submit()
    expect(await screen.findByText('No pudimos conectar con el banco. Intentá de nuevo en unos minutos.')).toBeInTheDocument()
    const bodies = mockClassify('LLM')
    await userEvent.click(screen.getByRole('button', { name: 'Clasificar' }))
    expect(await screen.findByText('Fraude')).toBeInTheDocument()
    expect(bodies).toHaveLength(1)
  })

  it('updates the character counter', async () => {
    render()
    expect(screen.getByText('0/2000')).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Contanos qué pasó'), 'hola')
    await waitFor(() => expect(screen.getByText('4/2000')).toBeInTheDocument())
  })
})
