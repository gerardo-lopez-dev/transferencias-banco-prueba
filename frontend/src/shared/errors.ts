import { ApiError } from '../api/client'

/** Error codes the UI knows how to explain. Anything else gets the generic message. */
export const KNOWN_ERROR_CODES = [
  'INVALID_CREDENTIALS',
  'UPSTREAM_UNAVAILABLE',
  'NETWORK_ERROR',
  'INSUFFICIENT_FUNDS',
  'DAILY_LIMIT_EXCEEDED',
  'DESTINATION_NOT_FOUND',
  'DESTINATION_INACTIVE',
  'SAME_ACCOUNT',
  'CURRENCY_MISMATCH',
  'SOURCE_INACTIVE',
  'TRANSFER_NOT_FOUND',
  'TRANSFER_ALREADY_REVERSED',
  'REVERSAL_WINDOW_EXPIRED',
  'TRANSFER_NOT_REVERSIBLE',
  'REVERSAL_INSUFFICIENT_FUNDS',
  'RATE_LIMITED',
  'EXCHANGE_RATE_UNAVAILABLE',
  'AMOUNT_TOO_SMALL',
] as const
export type KnownErrorCode = (typeof KNOWN_ERROR_CODES)[number]

function isKnownCode(code: string): code is KnownErrorCode {
  return (KNOWN_ERROR_CODES as readonly string[]).includes(code)
}

const CONNECTION_MESSAGE = 'No pudimos conectar con el banco. Intentá de nuevo en unos minutos.'
const GENERIC_MESSAGE = 'Ocurrió un error inesperado. Intentá de nuevo.'

function messageForCode(code: KnownErrorCode): string {
  switch (code) {
    case 'INVALID_CREDENTIALS':
      return 'Usuario o contraseña inválidos'
    case 'UPSTREAM_UNAVAILABLE':
    case 'NETWORK_ERROR':
      return CONNECTION_MESSAGE
    case 'INSUFFICIENT_FUNDS':
      return 'Saldo insuficiente.'
    case 'DAILY_LIMIT_EXCEEDED':
      return 'Superaste el límite diario de transferencias para esta moneda.'
    case 'DESTINATION_NOT_FOUND':
      return 'No encontramos la cuenta de destino.'
    case 'DESTINATION_INACTIVE':
      return 'La cuenta de destino está inactiva.'
    case 'SAME_ACCOUNT':
      return 'No podés transferir a la misma cuenta.'
    case 'CURRENCY_MISMATCH':
      return 'La cuenta de destino tiene otra moneda.'
    case 'SOURCE_INACTIVE':
      return 'Tu cuenta de origen está inactiva.'
    case 'TRANSFER_NOT_FOUND':
      return 'No encontramos la transferencia.'
    case 'TRANSFER_ALREADY_REVERSED':
      return 'Esta transferencia ya estaba reversada.'
    case 'REVERSAL_WINDOW_EXPIRED':
      return 'Pasaron más de 24 horas desde que se completó.'
    case 'TRANSFER_NOT_REVERSIBLE':
      return 'Solo se pueden reversar transferencias completadas.'
    case 'REVERSAL_INSUFFICIENT_FUNDS':
      return 'La cuenta de destino no tiene saldo para devolver el dinero.'
    case 'RATE_LIMITED':
      return 'Demasiados intentos. Esperá un momento y volvé a probar.'
    case 'EXCHANGE_RATE_UNAVAILABLE':
      return 'No hay un tipo de cambio disponible. Probá más tarde.'
    case 'AMOUNT_TOO_SMALL':
      return 'El monto es demasiado chico para convertirlo a la moneda del destino.'
    default: {
      const unreachable: never = code
      return unreachable
    }
  }
}

/** True when the UI has a specific message for this error (otherwise it shows the generic one). */
export function hasSpecificMessage(error: unknown): boolean {
  return error instanceof ApiError && isKnownCode(error.code)
}

/** User-facing Spanish message for an error. Maps by `code`, never by message text. */
export function messageFor(error: unknown): string {
  if (error instanceof ApiError && isKnownCode(error.code)) return messageForCode(error.code)
  return GENERIC_MESSAGE
}

/** Message for the `rejectionReason` of a RECHAZADA transfer (same codes as the 422 errors). */
export function messageForRejection(reason: string): string {
  return isKnownCode(reason) ? messageForCode(reason) : GENERIC_MESSAGE
}

/**
 * Shown when a transfer may or may not have been applied (timeout, network failure, 502/503/504).
 * The key lives only in this screen: leaving it loses the key, so a new attempt could debit twice.
 */
export const TRANSFER_UNCERTAIN_MESSAGE =
  'No pudimos confirmar la transferencia. Si reintentás desde esta pantalla, no se va a debitar dos veces. Si salís, revisá «Mis transferencias» antes de cargarla de nuevo.'

/**
 * True when the outcome of a money mutation is unknown, so the same request (same idempotency key)
 * may be resent. Definitive answers (400, 404, 422...) are not uncertain.
 */
export function isUncertainOutcome(error: unknown): boolean {
  if (error instanceof ApiError) {
    return error.status === 0 || error.status === 502 || error.status === 503 || error.status === 504
  }
  if (error instanceof DOMException) return error.name === 'TimeoutError' || error.name === 'AbortError'
  return error instanceof TypeError
}

/** Message for a failed transfer: the timeout text when the outcome is uncertain, else by `code`. */
export function transferErrorMessage(error: unknown): string {
  return isUncertainOutcome(error) ? TRANSFER_UNCERTAIN_MESSAGE : messageFor(error)
}
