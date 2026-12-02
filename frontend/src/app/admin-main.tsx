import { StrictMode, useEffect } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClientProvider } from '@tanstack/react-query'
import { createBrowserRouter, RouterProvider } from 'react-router'
import '@/shared/styles/index.css'
import { initializeTheme } from '@/shared/theme/useTheme'
import { routes } from '@/shared/config/routes'
import { AdminLayout } from '@/pages/admin/AdminLayout'
import { AdminDashboardPage } from '@/pages/admin/AdminDashboardPage'
import { AdminUsersPage } from '@/pages/admin/AdminUsersPage'
import { AdminCommunitiesPage } from '@/pages/admin/AdminCommunitiesPage'
import { AdminPostsPage } from '@/pages/admin/AdminPostsPage'
import { NotFoundPage } from '@/pages/not-found/NotFoundPage'
import { RootLayout } from './RootLayout'
import { ForumLayout } from './shell/ForumLayout'
import { createQueryClient } from './queryClient'

// Public pages belong to the public document. A router navigation from the shared
// shell must load that document, including programmatic search navigation.
export function PublicDocument() {
  useEffect(() => { window.location.assign(window.location.href) }, [])
  return null
}

const router = createBrowserRouter([{ element: <RootLayout />, children: [{
  element: <ForumLayout />, children: [
    { path: routes.admin, element: <AdminLayout />, children: [
      { index: true, element: <AdminDashboardPage /> },
      { path: routes.adminCommunities, element: <AdminCommunitiesPage /> },
      { path: routes.adminUsers, element: <AdminUsersPage /> },
      { path: routes.adminPosts, element: <AdminPostsPage /> },
    ] },
    { path: '/admin/*', element: <NotFoundPage /> },
    { path: '*', element: <PublicDocument /> },
  ],
}] }])

initializeTheme()
createRoot(document.getElementById('root')!).render(
  <StrictMode><QueryClientProvider client={createQueryClient()}><RouterProvider router={router} /></QueryClientProvider></StrictMode>,
)
