import type { RouteObject } from 'react-router'
import { routes } from '@/shared/config/routes'
import { AdminLayout } from '@/pages/admin/AdminLayout'
import { AdminDashboardPage } from '@/pages/admin/AdminDashboardPage'
import { AdminUsersPage } from '@/pages/admin/AdminUsersPage'
import { AdminCommunitiesPage } from '@/pages/admin/AdminCommunitiesPage'
import { AdminPostsPage } from '@/pages/admin/AdminPostsPage'
import { NotFoundPage } from '@/pages/not-found/NotFoundPage'
import { RootLayout } from './RootLayout'
import { PublicDocument } from './PublicDocument'
import { ForumLayout } from './shell/ForumLayout'

export const adminDocumentRoutes: RouteObject[] = [{ element: <RootLayout />, children: [{
  element: <ForumLayout />, children: [
    { path: routes.adminApp, element: <AdminLayout />, children: [
      { index: true, element: <AdminDashboardPage /> },
      { path: '/admin-app/index.html', element: <AdminDashboardPage /> },
      { path: routes.adminCommunities, element: <AdminCommunitiesPage /> },
      { path: routes.adminUsers, element: <AdminUsersPage /> },
      { path: routes.adminPosts, element: <AdminPostsPage /> },
    ] },
    { path: '/admin-app/*', element: <NotFoundPage /> },
    { path: '*', element: <PublicDocument /> },
  ],
}] }]
