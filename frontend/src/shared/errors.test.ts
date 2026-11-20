import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/client'
import { isUncertainOutcome, messageFor, transferErrorMessage } from './errors'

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

describe('rate limiting', () => {
  const rateLimited = new ApiError({ status: 429, code: 'RATE_LIMITED', detail: 'x' })

  it('maps RATE_LIMITED to the wait message', () => {
    expect(messageFor(rateLimited)).toBe('Demasiados intentos. Esperá un momento y volvé a probar.')
  })

  it('is not an uncertain outcome: the request never reached the bank', () => {
    expect(isUncertainOutcome(rateLimited)).toBe(false)
    expect(transferErrorMessage(rateLimited)).toBe('Demasiados intentos. Esperá un momento y volvé a probar.')
  })
})

describe('transfer errors', () => {
  it.each([
    ['INSUFFICIENT_FUNDS', 'Saldo insuficiente.'],
    ['DAILY_LIMIT_EXCEEDED', 'Superaste el límite diario de transferencias para esta moneda.'],
    ['DESTINATION_NOT_FOUND', 'No encontramos la cuenta de destino.'],
    ['DESTINATION_INACTIVE', 'La cuenta de destino está inactiva.'],
    ['SAME_ACCOUNT', 'No podés transferir a la misma cuenta.'],
    ['CURRENCY_MISMATCH', 'La cuenta de destino tiene otra moneda.'],
    ['SOURCE_INACTIVE', 'Tu cuenta de origen está inactiva.'],
    ['EXCHANGE_RATE_UNAVAILABLE', 'No hay un tipo de cambio disponible. Probá más tarde.'],
    ['AMOUNT_TOO_SMALL', 'El monto es demasiado chico para convertirlo a la moneda del destino.'],
  ])('maps %s', (code, message) => {
    expect(messageFor(apiError(code))).toBe(message)
  })

  it.each(['EXCHANGE_RATE_UNAVAILABLE', 'AMOUNT_TOO_SMALL'])('%s is a definitive 422, not an uncertain outcome', (code) => {
    const error = new ApiError({ status: 422, code, detail: 'x' })
    expect(isUncertainOutcome(error)).toBe(false)
    expect(transferErrorMessage(error)).toBe(messageFor(error))
  })

  it('treats IDEMPOTENCY_KEY_REUSED as generic', () => {
    expect(messageFor(apiError('IDEMPOTENCY_KEY_REUSED'))).toBe('Ocurrió un error inesperado. Intentá de nuevo.')
  })

  it.each([0, 502, 503, 504])('status %s is an uncertain outcome', (status) => {
    const error = new ApiError({ status, code: 'X', detail: 'x' })
    expect(isUncertainOutcome(error)).toBe(true)
    expect(transferErrorMessage(error)).toContain('no se va a debitar dos veces')
  })

  it.each([400, 404, 422, 500])('status %s is a definitive outcome', (status) => {
    expect(isUncertainOutcome(new ApiError({ status, code: 'X', detail: 'x' }))).toBe(false)
  })

  it('treats a TimeoutError or AbortError as uncertain', () => {
    expect(isUncertainOutcome(new DOMException('t', 'TimeoutError'))).toBe(true)
    expect(isUncertainOutcome(new DOMException('a', 'AbortError'))).toBe(true)
  })
})
