import { createContext, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { getMe } from '@/shared/api/auth'
import {
  getNotificationPreferences,
  getUnreadNotificationCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  updateNotificationPreferences,
} from '@/shared/api/notifications'
import type {
  NotificationListParams,
  NotificationPreferences,
} from '@/shared/api/contracts/notifications'
import { queryKeys } from '@/shared/api/queryKeys'

export type { NotificationItem, NotificationPreferences } from '@/shared/api/contracts/notifications'

interface NotificationContextValue {
  authenticated: boolean
  userId: number | null
  userLoading: boolean
  unreadCount: number | undefined
  unreadLoading: boolean
  unreadError: string | null
  preferences: NotificationPreferences
  preferencesLoading: boolean
  preferencesSaving: boolean
  preferencesLoadError: string | null
  preferencesSaveError: string | null
  retryPreferences: () => Promise<void>
  actionError: string | null
  markRead: (id: number) => Promise<void>
  markAllRead: () => Promise<void>
  setPreference: (key: keyof NotificationPreferences, enabled: boolean) => void
}

const DEFAULT_PREFERENCES: NotificationPreferences = { comments: true, milestones: true }
const NotificationContext = createContext<NotificationContextValue | null>(null)

function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : 'Something went wrong. Please try again.'
}

export function NotificationProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const [actionError, setActionError] = useState<string | null>(null)
  const [notificationToast, setNotificationToast] = useState<{ id: number; userId: number; count: number } | null>(null)
  const previousUnread = useRef<{ userId: number; count: number } | null>(null)
  const me = useQuery({ queryKey: queryKeys.me, queryFn: getMe })
  const authenticated = me.data != null
  const userId = me.data?.id ?? null
  const unread = useQuery({
    queryKey: queryKeys.notifications.unreadCount(userId),
    queryFn: getUnreadNotificationCount,
    enabled: authenticated,
    refetchInterval: 30_000,
  })
  useEffect(() => {
    const count = unread.data?.count
    if (!authenticated || userId === null || count === undefined) {
      previousUnread.current = null
      return
    }

    const previous = previousUnread.current
    previousUnread.current = { userId, count }
    if (previous && previous.userId === userId && count > previous.count) {
      setNotificationToast({ id: Date.now(), userId, count: count - previous.count })
      // New notifications arrived: a list on screen refetches now; a list not on screen only goes stale.
      void queryClient.invalidateQueries({ queryKey: queryKeys.notifications.lists(userId) })
    }
  }, [authenticated, queryClient, unread.data?.count, userId])
  useEffect(() => {
    if (!notificationToast) return
    const timeout = window.setTimeout(() => setNotificationToast(null), 6_000)
    return () => window.clearTimeout(timeout)
  }, [notificationToast])
  const preferences = useQuery({
    queryKey: queryKeys.notifications.preferences(userId),
    queryFn: getNotificationPreferences,
    enabled: authenticated,
  })

  const refreshNotifications = (forUserId: number | null) => Promise.all([
    queryClient.invalidateQueries({ queryKey: queryKeys.notifications.lists(forUserId) }),
    queryClient.invalidateQueries({ queryKey: queryKeys.notifications.unreadCount(forUserId) }),
  ])
  const readOne = useMutation({
    mutationFn: ({ id }: { id: number; userId: number | null }) => markNotificationRead(id),
    onSuccess: (_data, variables) => refreshNotifications(variables.userId),
  })
  const readAll = useMutation({
    mutationFn: (_variables: { userId: number | null }) => markAllNotificationsRead(),
    onSuccess: (_data, variables) => refreshNotifications(variables.userId),
  })
  const savePreferences = useMutation({
    mutationFn: ({ preferences: next }: { userId: number | null; preferences: NotificationPreferences }) =>
      updateNotificationPreferences(next),
    // The save reply is the stored state, so no second request is needed.
    onSuccess: (saved, variables) => {
      queryClient.setQueryData(queryKeys.notifications.preferences(variables.userId), saved)
    },
  })

  async function markRead(id: number) {
    setActionError(null)
    try {
      await readOne.mutateAsync({ id, userId })
    } catch (error) {
      setActionError(messageOf(error))
      throw error
    }
  }

  async function markAllRead() {
    setActionError(null)
    try {
      await readAll.mutateAsync({ userId })
    } catch (error) {
      setActionError(messageOf(error))
      throw error
    }
  }

  const value: NotificationContextValue = {
    authenticated,
    userId,
    userLoading: me.isPending,
    unreadCount: authenticated ? unread.data?.count : undefined,
    unreadLoading: me.isPending || (authenticated && unread.isPending),
    unreadError: authenticated && unread.isError ? messageOf(unread.error) : null,
    preferences: preferences.data ?? DEFAULT_PREFERENCES,
    // Only a load with nothing to show counts; background refreshes keep the current values on screen.
    preferencesLoading: me.isPending || (authenticated && preferences.data === undefined && (preferences.isPending || preferences.isFetching)),
    preferencesSaving: savePreferences.isPending,
    preferencesLoadError: preferences.isError ? messageOf(preferences.error) : null,
    preferencesSaveError: savePreferences.error ? messageOf(savePreferences.error) : null,
    retryPreferences: async () => {
      await preferences.refetch()
    },
    actionError,
    markRead,
    markAllRead,
    setPreference: (key, enabled) => {
      savePreferences.mutate({
        userId,
        preferences: { ...(preferences.data ?? DEFAULT_PREFERENCES), [key]: enabled },
      })
    },
  }

  return (
    <NotificationContext.Provider value={value}>
      {children}
      {authenticated && notificationToast?.userId === userId && (
        <div
          key={notificationToast.id}
          role="status"
          aria-live="polite"
          aria-atomic="true"
          className="fixed right-4 top-20 z-50 flex max-w-[calc(100vw-2rem)] items-center gap-4 rounded-lg border border-line bg-bg px-4 py-3 text-small text-ink shadow-lg"
        >
          <span>
            You have {notificationToast.count} new {notificationToast.count === 1 ? 'notification' : 'notifications'}
          </span>
          <button
            type="button"
            aria-label="Dismiss notification message"
            className="cursor-pointer text-muted hover:text-ink"
            onClick={() => setNotificationToast(null)}
          >
            ×
          </button>
        </div>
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

// oxlint-disable-next-line react/only-export-components
export function useNotificationList(params: NotificationListParams) {
  const { authenticated, userId } = useNotifications()
  return useQuery({
    queryKey: queryKeys.notifications.list(userId, params),
    queryFn: () => listNotifications(params),
    enabled: authenticated,
  })
}
