import { createBrowserRouter, type RouteObject } from 'react-router'
import { Layout, NotFound } from './Layout'

export const routes: RouteObject[] = [
  { path: '/', element: <Layout /> },
  { path: '*', element: <NotFound /> },
]

export const router = createBrowserRouter(routes)
