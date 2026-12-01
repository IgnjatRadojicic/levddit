import { createBrowserRouter } from 'react-router'
import { COMMUNITY_PATTERN, POST_PATTERN, routes, SUBMIT_PATTERN, USER_PATTERN } from '@/shared/config/routes'
import { HomePage } from '@/pages/home/HomePage'
import { DiscoverPage } from '@/pages/communities/DiscoverPage'
import { CommunityPage } from '@/pages/community/CommunityPage'
import { AdminLayout } from '@/pages/admin/AdminLayout'
import { AdminCommunitiesPage } from '@/pages/admin/AdminCommunitiesPage'
import { AdminUsersPage } from '@/pages/admin/AdminUsersPage'
import { AdminPostsPage } from '@/pages/admin/AdminPostsPage'
import { AdminDashboardPage } from '@/pages/admin/AdminDashboardPage'
import { ProfilePage } from '@/pages/profile/ProfilePage'
import { ChangePasswordPage } from '@/pages/profile/ChangePasswordPage'
import { DeleteAccountPage } from '@/pages/profile/DeleteAccountPage'
import { NotificationPreferencesPage } from '@/pages/profile/NotificationPreferencesPage'
import { NotificationsPage } from '@/pages/notifications/NotificationsPage'
import { PublicProfilePage } from '@/pages/profile/PublicProfilePage'
import { AuthLayout } from '@/pages/auth/AuthLayout'
import { SignInPage } from '@/pages/auth/SignInPage'
import { SignUpPage } from '@/pages/auth/SignUpPage'
import { NotFoundPage } from '@/pages/not-found/NotFoundPage'
import { PostPage } from '@/pages/post/PostPage'
import { SubmitPage } from '@/pages/submit/SubmitPage'
import { ForumLayout } from './shell/ForumLayout'
import { RootLayout } from './RootLayout'

/** The forum's route table. Forum screens render inside ForumLayout; sign-in and sign-up have their own frame. */
export const router = createBrowserRouter([
  {
    path: routes.home,
    element: <RootLayout />,
    errorElement: <NotFoundPage />,
    children: [
      {
        element: <ForumLayout />,
        children: [
          { index: true, element: <HomePage /> },
          {
            path: routes.admin,
            element: <AdminLayout />,
            children: [
              { index: true, element: <AdminDashboardPage /> },
              { path: routes.adminCommunities, element: <AdminCommunitiesPage /> },
              { path: routes.adminUsers, element: <AdminUsersPage /> },
              { path: routes.adminPosts, element: <AdminPostsPage /> },
            ],
          },
          { path: routes.profile, element: <ProfilePage /> },
          { path: routes.notificationPreferences, element: <NotificationPreferencesPage /> },
          { path: routes.changePassword, element: <ChangePasswordPage /> },
          { path: routes.deleteAccount, element: <DeleteAccountPage /> },
          { path: routes.notifications, element: <NotificationsPage /> },
          { path: USER_PATTERN, element: <PublicProfilePage /> },
          { path: routes.communities, element: <DiscoverPage /> },
          { path: COMMUNITY_PATTERN, element: <CommunityPage /> },
          { path: POST_PATTERN, element: <PostPage /> },
          { path: SUBMIT_PATTERN, element: <SubmitPage /> },
          { path: '*', element: <NotFoundPage /> },
        ],
      },
      {
        element: <AuthLayout />,
        children: [
          { path: routes.signIn, element: <SignInPage /> },
          { path: routes.signUp, element: <SignUpPage /> },
        ],
      },
    ],
  },
])
