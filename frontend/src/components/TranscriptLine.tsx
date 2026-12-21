import { useState } from 'react'
import type { TranscriptInfo } from '../api/assessments'

/** AINT-42: below this, Google is unsure enough that reviewers should listen rather than read. */
export const LOW_CONFIDENCE = 0.75

/** A spoken answer's transcript, with where it came from, how sure the recogniser was, and the AI's corrections. */
export function TranscriptLine({ text, info }: { text: string | undefined; info?: TranscriptInfo | null }) {
  const [showOriginal, setShowOriginal] = useState(false)
  if (!text) return <span className="muted">No transcript (recorded in a browser without speech-to-text).</span>
  const low = info?.confidence != null && info.confidence < LOW_CONFIDENCE
  const source =
    info?.source === 'google'
      ? `Google Speech-to-Text${info.confidence != null ? ` · ${Math.round(info.confidence * 100)}% sure` : ''}`
      : info?.source === 'browser'
        ? 'Browser speech recognition (less accurate)'
        : null
  return (
    <span className="muted" style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
      <span>Transcript: {showOriginal && info?.original ? info.original : text}</span>
      <span style={{ fontSize: 12 }}>
        {source && <>🗣 {source}</>}
        {low && (
          <strong role="note" style={{ color: 'var(--color-warning, #b45309)' }}>
            {source ? ' · ' : ''}⚠ Low confidence — listen to the recording before judging
          </strong>
        )}
        {info?.original && (
          <>
            {source || low ? ' · ' : ''}✨ Technical terms corrected by AI{' '}
            <button type="button" className="link-button" onClick={() => setShowOriginal(!showOriginal)}>
              {showOriginal ? 'Show corrected' : 'Show as recognised'}
            </button>
          </>
        )}
      </span>
    </span>
  )
}
