import type { components } from './schema'

export type Problem = components['schemas']['Problem']
export type Account = components['schemas']['Account']
export type LedgerEntry = components['schemas']['LedgerEntry']
export type LedgerEntryPage = components['schemas']['LedgerEntryPage']
export type Transfer = components['schemas']['Transfer']
export type TransferPage = components['schemas']['TransferPage']
export type Notification = components['schemas']['Notification']
export type OperatorTransfer = components['schemas']['OperatorTransfer']
export type OperatorTransferPage = components['schemas']['OperatorTransferPage']
export type ReversalRequest = components['schemas']['ReversalRequest']
export type ClaimClassification = components['schemas']['ClaimClassification']
export type ClaimRequest = components['schemas']['ClaimRequest']
export type TransferRequest = components['schemas']['TransferRequest']
export type TransferQuoteRequest = components['schemas']['TransferQuoteRequest']
export type TransferQuote = components['schemas']['TransferQuote']

type FieldErrors = Problem['errors']

/** Error raised for any non-ok response or network failure. */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly detail: string
  readonly correlationId: string | undefined
  readonly errors: FieldErrors
  /** Id of the recorded RECHAZADA transfer, when the API sends it (422 rejections). */
  readonly transferId: string | undefined
  /** Request path that failed (e.g. `/api/v1/accounts`), when known. */
  readonly path: string | undefined

  constructor(init: {
    status: number
    code: string
    detail: string
    correlationId?: string | undefined
    errors?: FieldErrors
    transferId?: string | undefined
    path?: string | undefined
  }) {
    super(init.detail)
    this.name = 'ApiError'
    this.status = init.status
    this.code = init.code
    this.detail = init.detail
    this.correlationId = init.correlationId
    this.errors = init.errors
    this.transferId = init.transferId
    this.path = init.path
  }
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  headers?: Record<string, string>
  signal?: AbortSignal
}

function isProblem(value: unknown): value is Problem {
  if (typeof value !== 'object' || value === null) return false
  const v = value as Record<string, unknown>
  return typeof v.status === 'number' && typeof v.code === 'string'
}

async function toApiError(response: Response, path: string): Promise<ApiError> {
  const contentType = response.headers.get('content-type') ?? ''
  if (contentType.includes('application/problem+json')) {
    try {
      const data: unknown = await response.json()
      if (isProblem(data)) {
        return new ApiError({
          status: data.status,
          code: data.code,
          detail: data.detail,
          correlationId: data.correlationId,
          errors: data.errors,
          transferId: data.transferId,
          path,
        })
      }
    } catch {
      // fall through to the generic error
    }
  }
  return new ApiError({
    status: response.status,
    code: 'UNEXPECTED_RESPONSE',
    detail: response.statusText || 'Unexpected response',
    path,
  })
}

/**
 * Typed JSON request over relative URLs (`/api/...`, `/bff/...`).
 * The browser never sees the JWT: the BFF keeps it in an HttpOnly cookie.
 */
export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  return (await requestWithHeaders<T>(path, options)).data
}

/** Like `request`, but also returns the response headers (e.g. `X-Classifier-Source`). */
export async function requestWithHeaders<T>(
  path: string,
  options: RequestOptions = {},
): Promise<{ data: T; headers: Headers }> {
  // The trace starts in the browser: the BFF and the backend keep this id in their logs, the audit and the
  // error body, so a «Código de seguimiento» shown to the user finds the whole request (RA4).
  const headers: Record<string, string> = {
    Accept: 'application/json',
    'X-Correlation-Id': crypto.randomUUID(),
    ...options.headers,
  }
  const init: RequestInit = {
    method: options.method ?? 'GET',
    credentials: 'same-origin',
    headers,
  }
  if (options.signal) init.signal = options.signal
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
    init.body = JSON.stringify(options.body)
  }

  let response: Response
  try {
    response = await fetch(path, init)
  } catch (cause) {
    if (cause instanceof DOMException && cause.name === 'AbortError') throw cause
    // `AbortSignal.timeout` rejects with a TimeoutError: the outcome is unknown, like a network failure.
    if (cause instanceof DOMException && cause.name === 'TimeoutError') {
      throw new ApiError({ status: 0, code: 'REQUEST_TIMEOUT', detail: 'Request timed out', path })
    }
    throw new ApiError({ status: 0, code: 'NETWORK_ERROR', detail: 'Network error', path })
  }

  if (!response.ok) throw await toApiError(response, path)
  if (response.status === 204) return { data: undefined as T, headers: response.headers }
  return { data: (await response.json()) as T, headers: response.headers }
}

export const api = {
  get: <T>(path: string, options?: Omit<RequestOptions, 'method' | 'body'>) =>
    request<T>(path, { ...options, method: 'GET' }),
  post: <T>(path: string, body?: unknown, options?: Omit<RequestOptions, 'method' | 'body'>) =>
    request<T>(path, { ...options, method: 'POST', body }),
  delete: <T>(path: string, options?: Omit<RequestOptions, 'method' | 'body'>) =>
    request<T>(path, { ...options, method: 'DELETE' }),
}
