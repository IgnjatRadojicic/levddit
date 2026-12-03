import { useEffect } from 'react'

/** Navigation from the admin shell to public routes loads the public document. */
export function PublicDocument() {
  useEffect(() => { window.location.assign(window.location.href) }, [])
  return null
}
