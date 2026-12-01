import { AccountPageFrame } from './AccountPageFrame'
import { useNotifications } from '@/features/notifications/NotificationContext'

export function NotificationPreferencesPage() {
  const { preferences, setPreference } = useNotifications()

  return (
    <AccountPageFrame title="Notification preferences">
      <p className="text-small text-muted">Choose which activity updates you’d like to receive in the app.</p>
      <div className="divide-y divide-line rounded-md border border-line">
        <label className="flex cursor-pointer items-start justify-between gap-4 p-4">
          <span>
            <span className="block text-small font-semibold text-ink">Comments on my posts</span>
            <span className="mt-1 block text-label text-muted">Get notified when someone comments on one of your posts.</span>
          </span>
          <input
            type="checkbox"
            aria-label="Comments on my posts"
            checked={preferences.comments}
            onChange={event => setPreference('comments', event.currentTarget.checked)}
            className="mt-1 size-5 flex-none accent-[var(--accent)]"
          />
        </label>
        <label className="flex cursor-pointer items-start justify-between gap-4 p-4">
          <span>
            <span className="block text-small font-semibold text-ink">Upvote milestones</span>
            <span className="mt-1 block text-label text-muted">Get notified when one of your posts reaches an upvote milestone.</span>
          </span>
          <input
            type="checkbox"
            aria-label="Upvote milestones"
            checked={preferences.milestones}
            onChange={event => setPreference('milestones', event.currentTarget.checked)}
            className="mt-1 size-5 flex-none accent-[var(--accent)]"
          />
        </label>
      </div>
      <p className="text-label text-muted">These demo settings are kept in memory and reset when you reload.</p>
    </AccountPageFrame>
  )
}
