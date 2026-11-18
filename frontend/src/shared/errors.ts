import { ApiError } from '../api/client'

/** Error codes the UI knows how to explain. Anything else gets the generic message. */
export const KNOWN_ERROR_CODES = ['INVALID_CREDENTIALS', 'UPSTREAM_UNAVAILABLE', 'NETWORK_ERROR'] as const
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
    default: {
      const unreachable: never = code
      return unreachable
    }
  }
}

/** User-facing Spanish message for an error. Maps by `code`, never by message text. */
export function messageFor(error: unknown): string {
  if (error instanceof ApiError && isKnownCode(error.code)) return messageForCode(error.code)
  return GENERIC_MESSAGE
}
