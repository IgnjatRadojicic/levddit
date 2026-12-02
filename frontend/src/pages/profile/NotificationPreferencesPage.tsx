import { AccountPageFrame } from './AccountPageFrame'
import { useNotifications } from '@/features/notifications/NotificationContext'

export function NotificationPreferencesPage() {
  const {
    authenticated,
    preferences,
    preferencesLoadError,
    preferencesLoading,
    preferencesSaveError,
    preferencesSaving,
    retryPreferences,
    setPreference,
    userLoading,
  } = useNotifications()

  async function retryLoad() {
    try {
      await retryPreferences()
    } catch {
      // The load error remains visible and the retry button stays available.
    }
  }

  return (
    <AccountPageFrame title="Notification preferences">
      <p className="text-small text-muted">Choose which activity updates you’d like to receive in the app.</p>
      {preferencesLoading || userLoading ? (
        <p role="status" className="text-small text-muted">Loading preferences…</p>
      ) : !authenticated ? (
        <p className="text-small text-muted">Log in to manage your notification preferences.</p>
      ) : null}
      {preferencesLoadError && (
        <div>
          <p role="alert" className="text-small text-danger">Preferences could not be loaded: {preferencesLoadError}</p>
          <button type="button" onClick={() => { void retryLoad() }} disabled={preferencesLoading}
            className="mt-2 cursor-pointer text-small font-medium text-accent hover:underline disabled:cursor-wait disabled:opacity-60">
            Retry loading preferences
          </button>
        </div>
      )}
      {preferencesSaveError && (
        <p role="alert" className="text-small text-danger">
          Preferences could not be saved: {preferencesSaveError}. Change a setting to try again.
        </p>
      )}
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
            disabled={!authenticated || preferencesLoading || preferencesSaving || Boolean(preferencesLoadError)}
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
            disabled={!authenticated || preferencesLoading || preferencesSaving || Boolean(preferencesLoadError)}
            className="mt-1 size-5 flex-none accent-[var(--accent)]"
          />
        </label>
      </div>
      <p className="text-label text-muted">Your preferences are saved to your account.</p>
    </AccountPageFrame>
  )
}
