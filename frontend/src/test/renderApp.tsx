import { QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import { createMemoryRouter, RouterProvider, type RouteObject } from 'react-router'
import { Toaster } from '@/components/ui/sonner'
import { setSessionExpiryNavigator } from '../app/sessionExpiry'
import { createQueryClient } from '../app/queryClient'

/** Renders a route table with a data router (memory history), toasts and the 401 hook wired. */
export function renderApp(routes: RouteObject[], route: string) {
  const queryClient = createQueryClient()
  const router = createMemoryRouter(routes, { initialEntries: [route] })
  setSessionExpiryNavigator((to) => router.navigate(to, { replace: true }))
  const utils = render(
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
      <Toaster position="top-right" richColors />
    </QueryClientProvider>,
  )
  return { ...utils, router, queryClient }
}
