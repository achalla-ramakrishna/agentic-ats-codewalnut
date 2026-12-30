import type { PlaceKey } from '../api/openingDashboard'

/** The agreed hiring flow, in order. Every page that lists candidates uses these names and numbers (INT-56). */
export const HIRING_STEPS: { key: PlaceKey; label: string; name: string }[] = (
  [
    ['CALL', '15 min call'],
    ['AI_INTERVIEW', 'AI interview'],
    ['CODING', 'Coding assignment'],
    ['IN_PERSON', 'In person interview'],
    ['HR', 'HR round'],
    ['OFFER', 'Offer'],
  ] as const
).map(([key, label], i) => ({ key, label, name: `Step ${i + 1} - ${label}` }))

export const stepName = (key: string | null | undefined) => HIRING_STEPS.find((s) => s.key === key)?.name
