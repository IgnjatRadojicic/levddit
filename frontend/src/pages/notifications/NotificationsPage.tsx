import { useState } from 'react'
import { Bell, CheckCheck, MessageCircle, Radio, TrendingUp } from 'lucide-react'
import { Link } from 'react-router'
import { useUrlPage } from '@/shared/hooks/useUrlPage'
import { Pagination } from '@/shared/ui/Pagination'
import { useStayOnExistingPage } from '@/features/posts/pastLastPage'
import { useNotifications } from '@/features/notifications/NotificationContext'
import type { NotificationItem } from '@/features/notifications/NotificationContext'
import { routes } from '@/shared/config/routes'
import { relativeTime } from '@/shared/lib/relativeTime'

type Filter = 'all' | 'unread'
const PAGE_SIZE = 5
const scrollToTop = () => window.scrollTo({ top: 0 })

function NotificationRow({ notification, onRead }: { notification: NotificationItem; onRead: () => void }) {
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
            onClick={onRead}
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
          <button type="button" onClick={onRead} className="mt-2 cursor-pointer text-label font-medium text-accent hover:underline">
            Mark as read
          </button>
        )}
      </div>
      {!notification.read && <span className="mt-2 size-2 flex-none rounded-full bg-accent" aria-label="Unread" />}
    </li>
  )
}

export function NotificationsPage() {
  const { notifications, unreadCount, markRead, markAllRead, receiveNotification } = useNotifications()
  const [filter, setFilter] = useState<Filter>('all')
  const [page, setPage] = useUrlPage(scrollToTop)
  const filtered = filter === 'unread' ? notifications.filter(notification => !notification.read) : notifications
  const totalPages = Math.ceil(filtered.length / PAGE_SIZE)
  useStayOnExistingPage(page, totalPages, false, setPage)
  const visible = filtered.slice(page * PAGE_SIZE, (page + 1) * PAGE_SIZE)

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
          <p className="mt-1 text-small text-muted">{unreadCount ? `${unreadCount} unread` : 'You’re all caught up.'}</p>
        </div>
        {unreadCount > 0 && (
          <button type="button" onClick={markAllRead} className="inline-flex items-center gap-2 rounded-btn px-3 py-2 text-small font-medium text-accent hover:bg-surface">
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

      {visible.length ? (
        <>
          <ul className="overflow-hidden rounded-lg border border-line bg-bg" aria-label="Your notifications">
            {visible.map(notification => (
              <NotificationRow key={notification.id} notification={notification} onRead={() => markRead(notification.id)} />
            ))}
          </ul>
          <Pagination
            page={page}
            totalPages={totalPages}
            totalElements={filtered.length}
            itemLabel="notifications"
            label="Notification pages"
            onChange={setPage}
          />
        </>
      ) : (
        <div className="rounded-lg border border-line bg-bg px-6 py-12 text-center">
          <Bell className="mx-auto size-8 text-muted" aria-hidden="true" />
          <h2 className="mt-3 text-lead font-semibold">{filter === 'unread' ? 'No unread notifications' : 'No notifications yet'}</h2>
          <p className="mt-1 text-small text-muted">When something happens on your posts, you’ll see it here.</p>
        </div>
      )}

      <aside className="rounded-lg border border-dashed border-line-strong bg-bg p-4 sm:flex sm:items-center sm:justify-between sm:gap-4">
        <div>
          <p className="text-small font-semibold text-ink">Preview a live notification</p>
          <p className="mt-1 text-label text-muted">Demo only — this creates a local sample and shows the popup.</p>
        </div>
        <button
          type="button"
          onClick={() => receiveNotification({
            title: 'New comment on your post',
            description: 'colleague_three replied: “This is a great question — thanks for sharing!”',
            postId: 3,
          })}
          className="mt-3 inline-flex flex-none items-center justify-center gap-2 rounded-btn border border-line-strong px-3 py-2 text-small font-semibold text-ink hover:bg-surface sm:mt-0"
        >
          <Radio className="size-4" aria-hidden="true" />
          Send test notification
        </button>
      </aside>
    </section>
  )
}
