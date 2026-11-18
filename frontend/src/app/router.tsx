import { createBrowserRouter, type RouteObject } from 'react-router'
import { AccountDetailPage } from '../features/accounts/AccountDetailPage'
import { AccountsPage } from '../features/accounts/AccountsPage'
import { ClaimAssistantPage } from '../features/claims/ClaimAssistantPage'
import { NotificationsPage } from '../features/notifications/NotificationsPage'
import { MyTransfersPage } from '../features/transfers/MyTransfersPage'
import { TransferDetailPage } from '../features/transfers/TransferDetailPage'
import { TransferPage } from '../features/transfers/TransferPage'
import { LoginPage } from '../features/authentication/LoginPage'
import { RequireRole } from '../features/authentication/RequireRole'
import { RootRedirect } from '../features/authentication/RootRedirect'
import { OperationsPage } from '../features/operations/OperationsPage'
import { Layout, NotFound } from './Layout'
import { setSessionExpiryNavigator } from './sessionExpiry'

export const routes: RouteObject[] = [
  { path: '/login', element: <LoginPage /> },
  { path: '/', element: <RootRedirect /> },
  {
    // Route guards are UX only: the API authorizes every call (CONSTITUTION VI-bis).
    element: <RequireRole role="CLIENTE" />,
    children: [
      {
        element: <Layout />,
        children: [
          { path: '/cuentas', element: <AccountsPage /> },
          { path: '/cuentas/:accountId', element: <AccountDetailPage /> },
          { path: '/transferir', element: <TransferPage /> },
          { path: '/transferencias', element: <MyTransfersPage /> },
          { path: '/transferencias/:id', element: <TransferDetailPage /> },
          { path: '/avisos', element: <NotificationsPage /> },
          { path: '/reclamos', element: <ClaimAssistantPage /> },
        ],
      },
    ],
  },
  {
    element: <RequireRole role="OPERADOR" />,
    children: [{ element: <Layout />, children: [{ path: '/operaciones', element: <OperationsPage /> }] }],
  },
  { path: '*', element: <NotFound /> },
]

export const router = createBrowserRouter(routes)

// The query client reports expired sessions through this hook (no circular import).
setSessionExpiryNavigator((to) => router.navigate(to, { replace: true }))
