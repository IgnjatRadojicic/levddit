import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { BellRing, X } from 'lucide-react'
import { Link } from 'react-router'
import { routes } from '@/shared/config/routes'

export interface NotificationItem {
  id: string
  title: string
  description: string
  createdAt: string
  read: boolean
  postId?: number
}

export interface NotificationPreferences {
  comments: boolean
  milestones: boolean
}

const sampleNotifications = [
  ['Your post received a new comment', 'colleague_two replied to your accessibility discussion.', 3],
  ['Your post reached 10 upvotes', '“How do you test accessibility?” reached an upvote milestone.', 3],
  ['Your post received a new comment', 'colleague_four added a thought to your VS Code extensions post.', 4],
  ['Your post reached 10 upvotes', '“Share your favourite VS Code extensions” reached an upvote milestone.', 4],
  ['Your post received a new comment', 'colleague_five replied to your discussion in l/backend.', 5],
  ['Your post received a new comment', 'colleague_six joined the conversation about accessibility.', 3],
  ['Your post reached 10 upvotes', '“Which test runner for a new React project?” reached an upvote milestone.', 1],
] as const

interface NotificationContextValue {
  notifications: NotificationItem[]
  unreadCount: number
  preferences: NotificationPreferences
  markRead: (id: string) => void
  markAllRead: () => void
  setPreference: (key: keyof NotificationPreferences, enabled: boolean) => void
  receiveNotification: (notification: Omit<NotificationItem, 'id' | 'createdAt' | 'read'>) => void
}

const NotificationContext = createContext<NotificationContextValue | null>(null)

function seedNotifications(): NotificationItem[] {
  const now = Date.now()
  const minutesAgo = (minutes: number) => new Date(now - minutes * 60_000).toISOString()
  return [
    {
      id: 'seed-comment-1',
      title: 'New comment on your post',
      description: 'colleague_one commented on “How do you test accessibility?”',
      createdAt: minutesAgo(8),
      read: false,
      postId: 3,
    },
    {
      id: 'seed-milestone-1',
      title: 'Your post reached 10 upvotes',
      description: '“How do you test accessibility?” reached an upvote milestone.',
      createdAt: minutesAgo(75),
      read: false,
      postId: 3,
    },
    ...sampleNotifications.map(([title, description, postId], index) => ({
      id: `seed-sample-${index}`,
      title,
      description,
      createdAt: minutesAgo(60 * (index + 3)),
      read: true,
      postId,
    })),
    {
      id: 'seed-comment-2',
      title: 'New comment on your post',
      description: 'colleague_two replied to your discussion in l/backend.',
      createdAt: minutesAgo(60 * 26),
      read: true,
      postId: 5,
    },
  ]
}

export function NotificationProvider({ children }: { children: ReactNode }) {
  const [notifications, setNotifications] = useState(seedNotifications)
  const [preferences, setPreferences] = useState<NotificationPreferences>({ comments: true, milestones: true })
  const [toast, setToast] = useState<NotificationItem | null>(null)
  const unreadCount = notifications.filter(notification => !notification.read).length

  useEffect(() => {
    if (!toast) return
    const timeout = window.setTimeout(() => setToast(null), 6000)
    return () => window.clearTimeout(timeout)
  }, [toast])

  const value: NotificationContextValue = {
    notifications,
    unreadCount,
    preferences,
    markRead: id => setNotifications(current => current.map(notification => (
      notification.id === id ? { ...notification, read: true } : notification
    ))),
    markAllRead: () => setNotifications(current => current.map(notification => ({ ...notification, read: true }))),
    setPreference: (key, enabled) => setPreferences(current => ({ ...current, [key]: enabled })),
    receiveNotification: notification => {
      const received: NotificationItem = {
        ...notification,
        id: `demo-${Date.now()}-${Math.random().toString(36).slice(2)}`,
        createdAt: new Date().toISOString(),
        read: false,
      }
      setNotifications(current => [received, ...current])
      setToast(received)
    },
  }

  return (
    <NotificationContext.Provider value={value}>
      {children}
      {toast && (
        <aside
          role="status"
          aria-live="polite"
          className="fixed right-4 top-[calc(var(--app-bar)+1rem)] z-[60] w-[min(24rem,calc(100vw-2rem))] animate-notification-in overflow-hidden rounded-lg border border-line bg-bg shadow-[0_16px_40px_-16px_rgb(20_24_51/0.35)] motion-reduce:animate-none"
        >
          <div className="flex items-start gap-3 p-4">
            <BellRing className="mt-0.5 size-5 flex-none text-accent" aria-hidden="true" />
            <Link
              to={toast.postId ? routes.post(toast.postId) : routes.notifications}
              onClick={() => {
                setNotifications(current => current.map(item => item.id === toast.id ? { ...item, read: true } : item))
                setToast(null)
              }}
              className="min-w-0 flex-1"
            >
              <span className="block text-small font-semibold text-ink">{toast.title}</span>
              <span className="mt-1 block text-label text-muted">{toast.description}</span>
            </Link>
            <button
              type="button"
              onClick={() => setToast(null)}
              aria-label="Dismiss notification"
              className="grid size-7 flex-none cursor-pointer place-items-center rounded-sm text-muted hover:bg-surface hover:text-ink"
            >
              <X className="size-4" aria-hidden="true" />
            </button>
          </div>
          <div className="h-1 bg-accent" />
        </aside>
      )}
    </NotificationContext.Provider>
  )
}

// oxlint-disable-next-line react/only-export-components
export function useNotifications(): NotificationContextValue {
  const context = useContext(NotificationContext)
  if (!context) throw new Error('useNotifications must be used within NotificationProvider')
  return context
}
