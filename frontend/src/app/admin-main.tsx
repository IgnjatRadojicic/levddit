import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClientProvider } from '@tanstack/react-query'
import { createBrowserRouter, RouterProvider } from 'react-router'
import '@/shared/styles/index.css'
import { initializeTheme } from '@/shared/theme/useTheme'
import { adminDocumentRoutes } from './admin-routes'
import { createQueryClient } from './queryClient'

const router = createBrowserRouter(adminDocumentRoutes)
initializeTheme()
createRoot(document.getElementById('root')!).render(
  <StrictMode><QueryClientProvider client={createQueryClient()}><RouterProvider router={router} /></QueryClientProvider></StrictMode>,
)
