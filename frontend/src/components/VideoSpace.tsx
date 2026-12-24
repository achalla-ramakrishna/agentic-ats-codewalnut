import { useCallback, useEffect, useState } from 'react'
import { bytes, closedVideos, deleteClosedVideos, deleteOldVideos, oldVideos, videoStorage, type VideoStorage } from '../api/aiInterviews'
import { Button } from './ui'

/**
 * Room for interview videos (AINT-19), with a warning before candidates hit upload errors, and (for
 * people who manage the opening) deleting the videos of rejected or withdrawn candidates (AINT-20).
 */
/** jobId: the opening, for deleting its rejected candidates' videos; leave it out where there is no opening (AI interviews). */
export function VideoSpace({ jobId, canEdit, asCard = false }: { jobId?: string; canEdit: boolean; asCard?: boolean }) {
  const [space, setSpace] = useState<VideoStorage | null>(null)
  const [closed, setClosed] = useState<{ candidates: number; videos: number; bytes: number } | null>(null)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const [days, setDays] = useState(7)
  const [withShortlisted, setWithShortlisted] = useState(false)
  const [old, setOld] = useState<{ candidates: number; videos: number; bytes: number } | null>(null)

  const load = useCallback(() => {
    videoStorage().then(setSpace).catch(() => setSpace(null))
    if (canEdit && jobId) closedVideos(jobId).then(setClosed).catch(() => setClosed(null))
  }, [jobId, canEdit])
  useEffect(load, [load])
  useEffect(() => {
    if (!canEdit) return
    oldVideos(days, withShortlisted).then(setOld).catch(() => setOld(null))
  }, [canEdit, days, withShortlisted, space])

  async function freeOld() {
    if (
      !old ||
      !window.confirm(
        `Delete ${old.videos} videos of ${old.candidates} AI interview(s) finished more than ${days} days ago, in all openings, freeing ${bytes(old.bytes)}?` +
          `${withShortlisted ? '' : ' Shortlisted (and later) candidates’ videos are kept.'} Transcripts, written answers, scores and reviews stay. This can’t be undone.`,
      )
    )
      return
    setBusy(true)
    try {
      const r = await deleteOldVideos(days, withShortlisted)
      setMessage(`Deleted ${r.videos} videos and freed ${bytes(r.bytes)}.`)
      load()
    } catch (e) {
      setMessage(e instanceof Error ? e.message : 'Could not delete the videos')
    } finally {
      setBusy(false)
    }
  }

  async function free() {
    if (!jobId || !closed || !window.confirm(`Delete ${closed.videos} videos of ${closed.candidates} rejected or withdrawn candidate(s), freeing ${bytes(closed.bytes)}? Their transcripts, written answers and reviews stay.`)) return
    setBusy(true)
    try {
      const r = await deleteClosedVideos(jobId)
      setMessage(`Deleted ${r.videos} videos and freed ${bytes(r.bytes)}.`)
      load()
    } catch (e) {
      setMessage(e instanceof Error ? e.message : 'Could not delete the videos')
    } finally {
      setBusy(false)
    }
  }

  if (!space) return null
  const known = space.totalBytes > 0
  const usedShare = known ? Math.min(1, (space.totalBytes - space.freeBytes) / space.totalBytes) : 0
  const low = !!space.warning
  return (
    <div className={asCard ? 'card stack' : 'stack'} style={{ gap: 6 }} role="region" aria-label="Space for videos">
      {asCard && <strong style={{ fontSize: 15 }}>🎥 AI interview videos</strong>}
      <div className="row" style={{ gap: 12, justifyContent: 'space-between', fontSize: 14 }}>
        <span>
          <strong>Space for videos:</strong> {known ? `${bytes(space.freeBytes)} free of ${bytes(space.totalBytes)}` : 'unknown'}
          {space.roomFor >= 0 && ` · room for about ${space.roomFor} more interview${space.roomFor === 1 ? '' : 's'}`}
          <span className="muted">
            {' '}
            ({space.interviews} recorded, {bytes(space.usedBytes)}; about {bytes(space.perInterviewBytes)} each)
          </span>
        </span>
        {canEdit && closed && closed.videos > 0 && (
          <Button size="sm" variant="secondary" disabled={busy} onClick={() => void free()}>
            {busy ? 'Deleting…' : `Free ${bytes(closed.bytes)}: delete rejected candidates’ videos (${closed.candidates})`}
          </Button>
        )}
      </div>
      {known && (
        <div className={`space-bar${low ? ' low' : ''}`} aria-hidden="true">
          <span style={{ width: `${Math.round(usedShare * 100)}%` }} />
        </div>
      )}
      {canEdit && (
        <div className="row" role="group" aria-label="Free space" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'center', fontSize: 13 }}>
          <span>Free space: delete videos of AI interviews finished more than</span>
          <input
            type="number"
            min={1}
            max={365}
            value={days}
            aria-label="Days"
            onChange={(e) => setDays(Math.max(1, Math.min(365, Number(e.target.value) || 1)))}
            style={{ width: 60 }}
          />
          <span>days ago, all openings</span>
          <label className="row" style={{ gap: 4 }}>
            <input type="checkbox" checked={withShortlisted} onChange={(e) => setWithShortlisted(e.target.checked)} /> include shortlisted
          </label>
          <Button size="sm" variant="secondary" disabled={busy || !old || old.videos === 0} onClick={() => void freeOld()}>
            {old && old.videos > 0 ? `Free ${bytes(old.bytes)} (${old.candidates} interviews)` : 'Nothing to free'}
          </Button>
          <span className="muted">Transcripts, scores and reviews stay.</span>
        </div>
      )}
      {space.warning && (
        <div role="alert" className="alert alert-error">
          {space.warning}
        </div>
      )}
      {message && (
        <div role="status" className="alert alert-info">
          {message}
        </div>
      )}
    </div>
  )
}
