import { http, HttpResponse, type RequestHandler } from 'msw'

// Handlers mirror app/api/openapi.yaml and app/api/bff.openapi.yaml.
export const handlers: RequestHandler[] = []

/** Absolute URL for a relative path (jsdom resolves relative fetches against the origin). */
export const url = (path: string) => new URL(path, window.location.origin).toString()

export function problem(status: number, code: string, detail = 'Problem') {
  return HttpResponse.json(
    {
      type: 'about:blank',
      title: detail,
      status,
      detail,
      code,
      correlationId: 'test-correlation-id',
    },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

export const clientSession = {
  username: 'cliente1',
  role: 'CLIENTE',
  expiresAt: '2030-01-01T00:00:00Z',
} as const

export const operatorSession = {
  username: 'operador1',
  role: 'OPERADOR',
  expiresAt: '2030-01-01T00:00:00Z',
} as const

type Session = typeof clientSession | typeof operatorSession

/** GET /bff/session: a valid session, or 401 NO_SESSION when `session` is null. */
export const getSessionHandler = (session: Session | null) =>
  http.get(url('/bff/session'), () =>
    session ? HttpResponse.json(session) : problem(401, 'NO_SESSION', 'No session'),
  )

/** DELETE /bff/session: 204. */
export const deleteSessionHandler = () =>
  http.delete(url('/bff/session'), () => new HttpResponse(null, { status: 204 }))
