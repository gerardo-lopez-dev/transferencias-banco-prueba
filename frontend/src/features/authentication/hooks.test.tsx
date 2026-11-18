import { QueryClientProvider } from '@tanstack/react-query'
import { act, renderHook, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import type { ReactNode } from 'react'
import { describe, expect, it } from 'vitest'
import { createQueryClient } from '../../app/queryClient'
import {
  clientSession,
  getSessionHandler,
  problem,
  url,
} from '../../test/handlers'
import { server } from '../../test/server'
import { useLogin } from './useLogin'
import { useLogout } from './useLogout'
import { SESSION_KEY, useSession } from './useSession'

function setup() {
  const queryClient = createQueryClient()
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  )
  return { queryClient, wrapper }
}

describe('useSession', () => {
  it('returns the session when the BFF has one', async () => {
    server.use(getSessionHandler(clientSession))
    const { wrapper } = setup()
    const { result } = renderHook(() => useSession(), { wrapper })
    await waitFor(() => expect(result.current.isSuccess).toBe(true))
    expect(result.current.data).toEqual(clientSession)
  })

  it('treats 401 NO_SESSION as "no session" (null), not as an error', async () => {
    server.use(getSessionHandler(null))
    const { wrapper } = setup()
    const { result } = renderHook(() => useSession(), { wrapper })
    await waitFor(() => expect(result.current.isSuccess).toBe(true))
    expect(result.current.data).toBeNull()
    expect(result.current.isError).toBe(false)
  })

  it('surfaces other failures as errors and does not retry', async () => {
    let calls = 0
    server.use(
      http.get(url('/bff/session'), () => {
        calls += 1
        return problem(503, 'UPSTREAM_UNAVAILABLE')
      }),
    )
    const { wrapper } = setup()
    const { result } = renderHook(() => useSession(), { wrapper })
    await waitFor(() => expect(result.current.isError).toBe(true))
    expect(calls).toBe(1)
  })

  it('rejects a response that does not match SessionInfo', async () => {
    server.use(http.get(url('/bff/session'), () => HttpResponse.json({ username: 'x', role: 'ROOT' })))
    const { wrapper } = setup()
    const { result } = renderHook(() => useSession(), { wrapper })
    await waitFor(() => expect(result.current.isError).toBe(true))
  })
})

describe('useLogin', () => {
  it('posts the credentials and stores the session under ["session"]', async () => {
    let body: unknown
    server.use(
      http.post(url('/bff/session'), async ({ request }) => {
        body = await request.json()
        return HttpResponse.json(clientSession)
      }),
    )
    const { queryClient, wrapper } = setup()
    const { result } = renderHook(() => useLogin(), { wrapper })
    await act(() => result.current.mutateAsync({ username: 'cliente1', password: 'Cliente1!2026' }))
    expect(body).toEqual({ username: 'cliente1', password: 'Cliente1!2026' })
    expect(queryClient.getQueryData(SESSION_KEY)).toEqual(clientSession)
  })

  it('does not touch the session on failure and exposes the ApiError', async () => {
    server.use(http.post(url('/bff/session'), () => problem(401, 'INVALID_CREDENTIALS')))
    const { queryClient, wrapper } = setup()
    const { result } = renderHook(() => useLogin(), { wrapper })
    await act(async () => {
      await result.current.mutateAsync({ username: 'a', password: 'b' }).catch(() => undefined)
    })
    await waitFor(() => expect(result.current.isError).toBe(true))
    expect(result.current.error).toMatchObject({ code: 'INVALID_CREDENTIALS' })
    expect(queryClient.getQueryData(SESSION_KEY)).toBeUndefined()
  })
})

describe('useLogout', () => {
  it('calls DELETE /bff/session and clears the session', async () => {
    let deleted = false
    server.use(
      http.delete(url('/bff/session'), () => {
        deleted = true
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { queryClient, wrapper } = setup()
    queryClient.setQueryData(SESSION_KEY, clientSession)
    const { result } = renderHook(() => useLogout(), { wrapper })
    await act(() => result.current.mutateAsync())
    expect(deleted).toBe(true)
    expect(queryClient.getQueryData(SESSION_KEY)).toBeNull()
  })

})
