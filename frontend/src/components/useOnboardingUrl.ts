import { useEffect, useState } from 'react'
import { getAuthConfig } from '../api/auth'

/** Where Onboarding Grove is (ADR-0059): undefined while it loads, null when the server doesn't know. */
export function useOnboardingUrl(): string | null | undefined {
  const [url, setUrl] = useState<string | null | undefined>(undefined)
  useEffect(() => {
    let here = true
    getAuthConfig()
      .then((c) => here && setUrl(c.onboardingUrl ?? null))
      .catch(() => here && setUrl(null))
    return () => {
      here = false
    }
  }, [])
  return url
}
