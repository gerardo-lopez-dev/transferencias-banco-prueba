import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { server } from '../test/server'
import { api, ApiError } from './client'

// Use absolute URLs in jsdom; MSW matches them against the relative path resolved on location.
const url = (path: string) => new URL(path, window.location.origin).toString()

describe('api client', () => {
  it('maps a problem+json 401 to ApiError', async () => {
    server.use(
      http.get(url('/api/v1/accounts'), () =>
        HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Unauthorized',
            status: 401,
            detail: 'Invalid credentials',
            code: 'UNAUTHORIZED',
            correlationId: 'abc-123',
          },
          { status: 401, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    )

    const error = await api.get('/api/v1/accounts').catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ status: 401, code: 'UNAUTHORIZED', correlationId: 'abc-123' })
  })

  it('maps a network failure to NETWORK_ERROR', async () => {
    server.use(http.get(url('/api/v1/accounts'), () => HttpResponse.error()))

    const error = await api.get('/api/v1/accounts').catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ code: 'NETWORK_ERROR' })
  })
})
