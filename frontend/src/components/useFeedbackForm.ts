import { useEffect, useRef, useState } from 'react'
import {
  submitFeedback,
  type Attendance,
  type Competency,
  type Feedback,
  type FeedbackDetail,
  type FeedbackInput,
  type FeedbackPage,
  type Rating,
} from '../api/interviews'

/** Scores and notes count only when the interview took place (fully or partly). */
export const tookPlace = (a: Attendance) => a === 'HELD' || a === 'ENDED_EARLY'

const startRatings = (areas: Competency[], mine: Rating[] | null | undefined): Rating[] =>
  areas.map((c) => mine?.find((r) => r.competency === c.name) ?? { competency: c.name, rating: null, note: null })

function start(page: FeedbackPage, detailed: boolean): FeedbackInput {
  const mine: Feedback | null = page.mine
  const detail: FeedbackDetail | undefined = detailed
    ? {
        coding: startRatings(page.codingAreas ?? [], mine?.detail?.coding),
        aiMatch: mine?.detail?.aiMatch ?? null,
        aiDifference: mine?.detail?.aiDifference ?? '',
        forHr: mine?.detail?.forHr ?? '',
      }
    : undefined
  return {
    attendance: mine?.attendance ?? 'HELD',
    ratings: startRatings(page.competencies, mine?.ratings),
    strengths: mine?.strengths ?? '',
    concerns: mine?.concerns ?? '',
    questionsAsked: mine?.questionsAsked ?? '',
    recommendation: mine?.recommendation ?? null,
    reason: mine?.reason ?? '',
    notes: mine?.notes ?? '',
    detail,
    hr:
      page.interview.round === 'HR'
        ? { expectedPay: mine?.hr?.expectedPay ?? '', noticePeriod: mine?.hr?.noticePeriod ?? '', canJoinOn: mine?.hr?.canJoinOn ?? null }
        : undefined,
  }
}

const change = (ratings: Rating[], name: string, patch: Partial<Rating>) =>
  ratings.map((r) => (r.competency === name ? { ...r, ...patch } : r))

/**
 * The state behind both feedback forms, short (INT-25) and detailed (INT-50): what was given before, a private draft saved
 * a couple of seconds after each change until it is submitted (INT-35), and what is needed to submit.
 */
export function useFeedbackForm(page: FeedbackPage, detailed: boolean, onSaved: (p: FeedbackPage) => void) {
  const [form, setForm] = useState<FeedbackInput>(() => start(page, detailed))
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const submitted = page.mine !== null && !page.mine.draft
  const [draftSavedAt, setDraftSavedAt] = useState<string | null>(page.mine?.draft ? page.mine.updatedAt : null)
  const scored = tookPlace(form.attendance)
  const unsaved = useRef(false)

  const set = (patch: Partial<FeedbackInput>) => {
    unsaved.current = true
    setForm((f) => ({ ...f, ...patch }))
  }
  const setRating = (name: string, patch: Partial<Rating>) => {
    unsaved.current = true
    setForm((f) => ({ ...f, ratings: change(f.ratings, name, patch) }))
  }
  const setDetail = (patch: Partial<FeedbackDetail>) => {
    unsaved.current = true
    setForm((f) => (f.detail ? { ...f, detail: { ...f.detail, ...patch } } : f))
  }
  const setCoding = (name: string, patch: Partial<Rating>) => {
    unsaved.current = true
    setForm((f) => (f.detail ? { ...f, detail: { ...f.detail, coding: change(f.detail.coding ?? [], name, patch) } } : f))
  }

  const body = (draft: boolean): FeedbackInput => ({
    ...form,
    ratings: scored ? form.ratings : [],
    recommendation: scored ? form.recommendation : null,
    draft,
  })

  /** Saves what changed; false when that failed. A submitted form is only saved by submitting it again. */
  async function saveDraft() {
    if (submitted) return true
    unsaved.current = false
    try {
      const p = await submitFeedback(page.interview.id, body(true))
      setDraftSavedAt(p.mine?.updatedAt ?? new Date().toISOString())
      return true
    } catch (e) {
      unsaved.current = true
      setError(e instanceof Error ? e.message : 'Could not save your draft')
      return false
    }
  }

  // Notes taken during the interview are never lost.
  useEffect(() => {
    if (!unsaved.current || submitted) return
    const t = window.setTimeout(() => {
      if (unsaved.current) void saveDraft()
    }, 2000)
    return () => window.clearTimeout(t)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [form])

  function problem(): string | null {
    if (!scored) return null
    if (form.ratings.every((r) => r.rating == null)) return 'Rate at least one area.'
    if (detailed) {
      const open = page.competencies.filter((c) => {
        const r = form.ratings.find((x) => x.competency === c.name)
        return c.need === 'MUST' && r?.rating == null && !r?.notDiscussed
      })
      if (open.length > 0) return `Rate these must-haves or choose Not discussed: ${open.map((c) => c.name).join(', ')}.`
    }
    if (!form.recommendation) return 'Choose Accepted or Rejected.'
    return form.reason.trim() ? null : 'Write the reason for your decision.'
  }

  async function submit() {
    const missing = problem()
    setError(missing)
    if (missing) return
    setBusy(true)
    try {
      unsaved.current = false
      onSaved(await submitFeedback(page.interview.id, body(false)))
    } catch (e) {
      unsaved.current = true
      setError(e instanceof Error ? e.message : 'Could not save your feedback')
    } finally {
      setBusy(false)
    }
  }

  return { form, set, setRating, setDetail, setCoding, scored, submitted, busy, error, draftSavedAt, saveDraft, submit, unsaved }
}

export type FeedbackFormState = ReturnType<typeof useFeedbackForm>
