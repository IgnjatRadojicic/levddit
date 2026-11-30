import { CircleAlert } from 'lucide-react'

export interface InactiveCommunityNoticeProps {
  name: string
}

/** What an admin sees for a permanently shut-down community: no actions, just an explanation. */
export function InactiveCommunityNotice({ name }: InactiveCommunityNoticeProps) {
  return (
    <div className="rounded-lg border border-line bg-bg px-card-pad py-10 text-center">
      <CircleAlert className="mx-auto size-8 text-muted" aria-hidden="true" />
      <h2 className="mt-2 text-h3">l/{name} is inactive</h2>
      <p className="mt-2 text-small text-muted">
        Its posts were removed and no longer appear on any feed. This shut-down cannot be undone.
      </p>
    </div>
  )
}
