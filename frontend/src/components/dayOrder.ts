import type { DayProgress, ProgressPerson } from '../api/tracker'

const time = (at: string | null) => (at ? new Date(at).getTime() : Number.MAX_SAFE_INTEGER)
const first = (a: boolean, b: boolean) => Number(b) - Number(a)
const byScore = (a: ProgressPerson, b: ProgressPerson) => (b.score ?? -1) - (a.score ?? -1)
/** PIPE-72: nearest to an offer first; at the same distance who needs us, who asked something, the best code, the longest wait. */
const nearest = (a: ProgressPerson, b: ProgressPerson) =>
  a.distance - b.distance || first(a.turn === 'US', b.turn === 'US') || first(a.asked, b.asked) || byScore(a, b) || time(a.since) - time(b.since)

export const ORDER = {
  near: ['Closest to an offer', nearest],
  best: ['Best first: résumé, projects, joining', (a, b) => first(a.turn !== 'OUT', b.turn !== 'OUT') || b.glance.best - a.glance.best || nearest(a, b)],
  wait: ['Waiting longest', (a, b) => first(a.turn !== 'OUT', b.turn !== 'OUT') || time(a.since) - time(b.since)],
  score: ['Best coding score', (a, b) => byScore(a, b) || nearest(a, b)],
  name: ['Name', (a, b) => a.name.localeCompare(b.name)],
} as const satisfies Record<string, readonly [string, (a: ProgressPerson, b: ProgressPerson) => number]>
export type Order = keyof typeof ORDER

export const everyone = (d: DayProgress) => [...d.waiting.people, ...d.others.people, ...d.closest.people]

/** Who needs the hiring team, the closest to an offer first: how Scout starts the day (ASK-11). */
export const whoNeedsUs = (d: DayProgress) => everyone(d).filter((p) => p.turn === 'US').sort(nearest)
