import { useState } from 'react'
import { Bell, CheckCheck, MessageCircle, TrendingUp } from 'lucide-react'
import { Link, useNavigate } from 'react-router'
import { useUrlPage } from '@/shared/hooks/useUrlPage'
import { Pagination } from '@/shared/ui/Pagination'
import { useStayOnExistingPage } from '@/features/posts/pastLastPage'
import { useNotificationList, useNotifications } from '@/features/notifications/NotificationContext'
import type { NotificationItem } from '@/features/notifications/NotificationContext'
import { routes } from '@/shared/config/routes'
import { relativeTime } from '@/shared/lib/relativeTime'

type Filter = 'all' | 'unread'
const PAGE_SIZE = 5
const scrollToTop = () => window.scrollTo({ top: 0 })

function NotificationRow({
  notification,
  onRead,
  onOpen,
}: {
  notification: NotificationItem
  onRead: () => Promise<void>
  onOpen: () => void
}) {
  return (
    <li className={`flex items-start gap-4 border-b border-line px-4 py-5 last:border-b-0 sm:px-6 ${notification.read ? 'bg-(--notification-read-bg)' : 'bg-(--notification-unread-bg)'}`}>
      <span className="mt-0.5 grid size-10 flex-none place-items-center rounded-full bg-surface text-accent">
        {notification.title.includes('upvote')
          ? <TrendingUp className="size-5" aria-hidden="true" />
          : <MessageCircle className="size-5" aria-hidden="true" />}
      </span>
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
          <Link
            to={notification.postId ? routes.post(notification.postId) : routes.notifications}
            onClick={event => {
              event.preventDefault()
              onOpen()
            }}
            className="text-small font-semibold text-ink hover:text-accent"
          >
            {notification.title}
          </Link>
          <time dateTime={notification.createdAt} className="text-label text-muted">
            {relativeTime(notification.createdAt)}
          </time>
        </div>
        <p className="mt-1 text-small leading-relaxed text-muted">{notification.description}</p>
        {!notification.read && (
          <button type="button" onClick={() => { void onRead().catch(() => undefined) }} className="mt-2 cursor-pointer text-label font-medium text-accent hover:underline">
            Mark as read
          </button>
        )}
      </div>
      {!notification.read && <span className="mt-2 size-2 flex-none rounded-full bg-accent" aria-label="Unread" />}
    </li>
  )
}

export function NotificationsPage() {
  const {
    authenticated,
    userLoading,
    unreadCount,
    unreadLoading,
    unreadError,
    markRead,
    markAllRead,
    actionError,
  } = useNotifications()
  const [filter, setFilter] = useState<Filter>('all')
  const [page, setPage] = useUrlPage(scrollToTop)
  const navigate = useNavigate()
  const notificationPage = useNotificationList({ page, size: PAGE_SIZE, unreadOnly: filter === 'unread' })
  const totalPages = notificationPage.data?.totalPages
  const visible = notificationPage.data?.content ?? []
  useStayOnExistingPage(page, totalPages, notificationPage.isPlaceholderData, setPage)

  async function openNotification(notification: NotificationItem) {
    try {
      await markRead(notification.id)
      navigate(routes.post(notification.postId))
    } catch {
      // The action error is rendered below; do not navigate if marking the notification failed.
    }
  }

  async function markAll() {
    try {
      await markAllRead()
    } catch {
      // The action error is rendered below.
    }
  }

  function changeFilter(next: Filter) {
    setFilter(next)
    setPage(0)
  }

  return (
    <section aria-labelledby="notifications-title" className="mx-auto grid max-w-3xl gap-4">
      <header className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="text-label font-semibold uppercase tracking-wide text-accent">Your activity</p>
          <h1 id="notifications-title" className="mt-1 text-h2">Notifications</h1>
          <p className="mt-1 text-small text-muted">
            {unreadLoading
              ? 'Loading unread count…'
              : unreadCount === undefined
                ? 'Unread count unavailable'
                : unreadCount ? `${unreadCount} unread` : 'You’re all caught up.'}
          </p>
        </div>
        {unreadCount !== undefined && unreadCount > 0 && (
          <button type="button" onClick={() => { void markAll() }} className="inline-flex items-center gap-2 rounded-btn px-3 py-2 text-small font-medium text-accent hover:bg-surface">
            <CheckCheck className="size-4" aria-hidden="true" />
            Mark all as read
          </button>
        )}
      </header>

      <div className="flex items-center justify-between gap-3 border-b border-line">
        <div className="flex gap-1" aria-label="Notification filter">
          {(['all', 'unread'] as const).map(option => (
            <button
              key={option}
              type="button"
              aria-pressed={filter === option}
              onClick={() => changeFilter(option)}
              className={`rounded-t-sm border-b-2 px-4 py-2 text-small font-semibold capitalize ${filter === option ? 'border-accent text-accent' : 'border-transparent text-muted hover:text-ink'}`}
            >
              {option}
            </button>
          ))}
        </div>
        <Link to={routes.notificationPreferences} className="text-small font-medium text-accent hover:underline">
          Settings
        </Link>
      </div>

      {actionError && <p role="alert" className="text-small text-danger">{actionError}</p>}
      {unreadError && <p role="alert" className="text-small text-danger">Unread count could not be loaded: {unreadError}</p>}

      {visible.length ? (
        <>
          <ul className="overflow-hidden rounded-lg border border-line bg-bg" aria-label="Your notifications">
            {visible.map(notification => (
              <NotificationRow
                key={notification.id}
                notification={notification}
                onRead={() => markRead(notification.id)}
                onOpen={() => { void openNotification(notification) }}
              />
            ))}
          </ul>
          <Pagination
            page={page}
            totalPages={totalPages ?? 0}
            totalElements={notificationPage.data?.totalElements ?? 0}
            itemLabel="notifications"
            label="Notification pages"
            onChange={setPage}
          />
        </>
      ) : userLoading || (authenticated && notificationPage.isPending) ? (
        <p role="status" className="rounded-lg border border-line bg-bg px-6 py-12 text-center text-small text-muted">
          Loading notifications…
        </p>
      ) : notificationPage.isError ? (
        <p role="alert" className="rounded-lg border border-line bg-bg px-6 py-12 text-center text-small text-danger">
          Could not load notifications. Please try again.
        </p>
      ) : !authenticated ? (
        <p className="rounded-lg border border-line bg-bg px-6 py-12 text-center text-small text-muted">
          Log in to see your notifications.
        </p>
      ) : (
        <div className="rounded-lg border border-line bg-bg px-6 py-12 text-center">
          <Bell className="mx-auto size-8 text-muted" aria-hidden="true" />
          <h2 className="mt-3 text-lead font-semibold">{filter === 'unread' ? 'No unread notifications' : 'No notifications yet'}</h2>
          <p className="mt-1 text-small text-muted">When something happens on your posts, you’ll see it here.</p>
        </div>
      )}

    </section>
  )
}
