import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/client'
import { messageFor } from './errors'

const apiError = (code: string, detail = 'ignored text') => new ApiError({ status: 400, code, detail })

describe('messageFor', () => {
  it('maps INVALID_CREDENTIALS', () => {
    expect(messageFor(apiError('INVALID_CREDENTIALS'))).toBe('Usuario o contraseña inválidos')
  })

  it.each(['UPSTREAM_UNAVAILABLE', 'NETWORK_ERROR'])('maps %s to the connection message', (code) => {
    expect(messageFor(apiError(code))).toBe(
      'No pudimos conectar con el banco. Intentá de nuevo en unos minutos.',
    )
  })

  it('uses the generic message for unknown codes', () => {
    expect(messageFor(apiError('SOMETHING_ELSE'))).toBe('Ocurrió un error inesperado. Intentá de nuevo.')
  })

  it('does not parse the message text', () => {
    expect(messageFor(apiError('SOMETHING_ELSE', 'INVALID_CREDENTIALS'))).toBe(
      'Ocurrió un error inesperado. Intentá de nuevo.',
    )
  })

  it('uses the generic message for non-ApiError values', () => {
    expect(messageFor(new Error('boom'))).toBe('Ocurrió un error inesperado. Intentá de nuevo.')
    expect(messageFor(undefined)).toBe('Ocurrió un error inesperado. Intentá de nuevo.')
  })
})
