import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import {
  CATEGORY_LABEL,
  resumeTest,
  saveAnswers,
  startTest,
  submitTest,
  listMyTests,
  reportActivity,
  type MyTest,
  type TakeTest,
} from '../api/assessments'
import { CodingQuestion } from '../components/CodingQuestion'
import { VideoAnswer, speechRecognition } from '../components/VideoAnswer'
import { Figure } from '../components/Figure'
import { Button, Card } from '../components/ui'
import { sectionTitle } from '../api/questionBank'
import { AiCall } from '../components/AiCall'
import { HonestyCheck } from '../components/HonestyCheck'
import { SignedOutNotice, isSignedOut } from '../components/SignedOut'
import '../components/tracker.css'
import './CandidateHomePage.css'

function clock(seconds: number) {
  const m = Math.floor(seconds / 60)
  const s = seconds % 60
  return `${m}:${String(s).padStart(2, '0')}`
}

/** The live camera on the start screen, so candidates can check how they look and sound. */
function VideoPreview({ stream }: { stream: MediaStream }) {
  const ref = useRef<HTMLVideoElement>(null)
  useEffect(() => {
    if (ref.current) ref.current.srcObject = stream
  }, [stream])
  return <video ref={ref} className="video-answer mirrored" autoPlay muted playsInline aria-label="Camera preview" />
}

/** A candidate taking a test: start screen, then the questions against a timer, saved as they go. */
export function TakeTestPage() {
  const { id = '' } = useParams()
  const [intro, setIntro] = useState<MyTest | null>(null)
  // A 15-minute live AI call has its own page (AINT-29).
  const [call, setCall] = useState<MyTest | null>(null)
  const [taking, setTaking] = useState<TakeTest | null>(null)
  const [answers, setAnswers] = useState<Record<string, string[]>>({})
  const [honest, setHonest] = useState(false)
  const [left, setLeft] = useState(0)
  const [done, setDone] = useState<MyTest | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState<'idle' | 'saving' | 'saved' | 'offline'>('idle')
  const [signedOut, setSignedOut] = useState(false)
  const dirty = useRef<Record<string, string[]>>({})
  const submitting = useRef(false)
  // Advisory signals for staff (ADR-0016): totals only, sent with the regular save.
  const activity = useRef({ tabSwitches: 0, pastes: 0, pastedChars: 0 })
  const reported = useRef('')
  // AI interviews (ADR-0030): the camera, the phase on screen, and whether an answer is being recorded.
  const [stream, setStream] = useState<MediaStream | null>(null)
  const [cameraError, setCameraError] = useState<string | null>(null)
  const [phaseIndex, setPhaseIndex] = useState(0)
  const [recording, setRecording] = useState(false)
  // AINT-24: shown when earlier answers sounded read out.
  const [warning, setWarning] = useState<string | null>(null)
  const isInterview = (taking?.test.category ?? intro?.category) === 'INTERVIEW'

  async function camera(): Promise<boolean> {
    setCameraError(null)
    if (stream) return true
    try {
      setStream(await navigator.mediaDevices.getUserMedia({ video: { width: 640, height: 480, frameRate: { ideal: 15, max: 20 } }, audio: true }))
      return true
    } catch {
      setCameraError('We couldn’t use your camera and microphone. Allow them for this site in the browser’s address bar, then try again.')
      return false
    }
  }

  // Turn the camera off when the interview ends or the page closes.
  useEffect(() => {
    if (!stream) return
    return () => stream.getTracks().forEach((t) => t.stop())
  }, [stream])
  useEffect(() => {
    if (done) setStream(null)
  }, [done])

  useEffect(() => {
    listMyTests()
      .then((tests) => {
        const t = tests.find((x) => x.id === id)
        if (!t) {
          setError('Test not found. Make sure you signed in with the email address the test was sent to.')
          return
        }
        if (t.format === 'CALL' || t.format === 'TECH_CALL') {
          setCall(t)
        } else if (t.status === 'STARTED') {
          resumeTest(id).then(begin).catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not open the test'))
        } else if (t.status === 'SUBMITTED') {
          setDone(t)
        } else {
          setIntro(t)
        }
      })
      .catch(() => setError('Could not load your tests'))
  }, [id])

  function begin(t: TakeTest) {
    setIntro(null)
    setTaking(t)
    setAnswers(t.answers)
    setLeft(t.secondsLeft)
  }

  const flush = useCallback(async () => {
    const signals = JSON.stringify(activity.current)
    if (signals !== reported.current) {
      reported.current = signals
      reportActivity(id, activity.current).catch(() => (reported.current = ''))
    }
    const pending = dirty.current
    if (!Object.keys(pending).length) return
    dirty.current = {}
    setSaving('saving')
    try {
      await saveAnswers(id, pending)
      setSaving('saved')
      setSignedOut(false)
    } catch (e) {
      dirty.current = { ...pending, ...dirty.current }
      setSaving('offline')
      if (isSignedOut(e)) setSignedOut(true)
    }
  }, [id])

  const submit = useCallback(async () => {
    if (submitting.current) return
    submitting.current = true
    try {
      setDone(await submitTest(id, { ...answers, ...dirty.current }))
      setTaking(null)
    } catch (e) {
      submitting.current = false
      if (isSignedOut(e)) setSignedOut(true)
      else setError(e instanceof Error ? e.message : 'Could not submit. Check your connection and try again.')
    }
  }, [id, answers])

  // Save every few seconds while answering.
  useEffect(() => {
    if (!taking) return
    const timer = window.setInterval(() => void flush(), 5000)
    return () => window.clearInterval(timer)
  }, [taking, flush])

  // Leaving the tab while the test is open is noted (a signal for people, not an automatic penalty).
  useEffect(() => {
    if (!taking) return
    const onVisibility = () => {
      if (document.visibilityState === 'hidden') activity.current = { ...activity.current, tabSwitches: activity.current.tabSwitches + 1 }
    }
    document.addEventListener('visibilitychange', onVisibility)
    return () => document.removeEventListener('visibilitychange', onVisibility)
  }, [taking])

  function pasted(chars: number) {
    activity.current = { ...activity.current, pastes: activity.current.pastes + 1, pastedChars: activity.current.pastedChars + chars }
  }

  // The countdown; at zero the test is submitted with what's answered.
  useEffect(() => {
    if (!taking) return
    const timer = window.setInterval(() => setLeft((s) => Math.max(0, s - 1)), 1000)
    return () => window.clearInterval(timer)
  }, [taking])
  useEffect(() => {
    if (taking && left === 0) void submit()
  }, [taking, left, submit])

  function answer(questionId: string, value: string[]) {
    setAnswers((a) => ({ ...a, [questionId]: value }))
    dirty.current = { ...dirty.current, [questionId]: value }
  }

  async function onStart() {
    setError(null)
    if (isInterview && !(await camera())) return
    try {
      begin(await startTest(id, isInterview && honest))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not start the test')
    }
  }

  const answered = taking
    ? taking.questions.filter((q) =>
        q.kind === 'CODING' || q.kind === 'VIDEO'
          ? (answers[q.id]?.[q.kind === 'VIDEO' ? 0 : 1] ?? '').trim() !== ''
          : (answers[q.id] ?? []).some((v) => v.trim() !== ''),
      ).length
    : 0
  const phases = taking ? [...new Set(taking.questions.map((q) => q.section ?? ''))] : []
  const phase = phases[Math.min(phaseIndex, Math.max(0, phases.length - 1))]
  const shown = taking ? taking.questions.filter((q) => !isInterview || (q.section ?? '') === phase) : []
  const lastPhase = !isInterview || phaseIndex >= phases.length - 1

  function confirmSubmit() {
    if (!taking) return
    if (recording) {
      window.alert('An answer is still recording or hasn’t uploaded yet. Finish it, or click Try uploading again, before submitting.')
      return
    }
    const missing = taking.questions.length - answered
    if (window.confirm(missing ? `${missing} question(s) unanswered. Submit anyway?` : 'Submit your answers? You can’t change them after.')) void submit()
  }
  const hasCoding = (intro?.category === 'CODING') || (taking?.questions.some((q) => q.kind === 'CODING') ?? false)

  if (call) {
    return (
      <div className="candidate">
        <header className="candidate-bar">
          <div className="brand">
            <img src="/favicon.svg" alt="" />
            <span>CodeWalnut Careers</span>
          </div>
        </header>
        <main className="candidate-main stack">
          <AiCall test={call} />
        </main>
      </div>
    )
  }

  return (
    <div className="candidate">
      <header className="candidate-bar">
        <div className="brand">
          <img src="/favicon.svg" alt="" />
          <span>CodeWalnut Careers</span>
        </div>
        {taking && (
          <div className="row" style={{ gap: 12 }}>
            <span className="muted" style={{ fontSize: 13 }}>
              {saving === 'saving' ? 'Saving…' : saving === 'saved' ? 'Saved' : saving === 'offline' ? 'Not saved — check your connection' : ''}
            </span>
            <strong role="timer" aria-label="Time left" className={left < 60 ? 'test-timer low' : 'test-timer'}>
              {clock(left)}
            </strong>
          </div>
        )}
      </header>
      <main className="candidate-main stack">
        {signedOut && <SignedOutNotice />}
        {error && (
          <div role="alert" className="alert alert-error">
            {error} <Link to="/">Back to my applications</Link>
          </div>
        )}
        {intro && (
          <Card className="stack">
            <h1 style={{ margin: 0 }}>{intro.title}</h1>
            <p className="muted" style={{ margin: 0 }}>
              {intro.category === 'INTERVIEW' ? `Recorded interview for ${intro.jobTitle}` : `${CATEGORY_LABEL[intro.category]} test for ${intro.jobTitle}`}
            </p>
            {intro.description && <p style={{ whiteSpace: 'pre-wrap', margin: 0 }}>{intro.description}</p>}
            {isInterview && (
              <div className="stack" style={{ gap: 8 }}>
                <ul style={{ margin: 0 }}>
                  <li>The interview goes phase by phase: introduction, work experience, skills, projects, architecture, a technical round, soft skills and readiness to join.</li>
                  <li>
                    For most questions you answer out loud on camera. Each spoken question appears only when you click <strong>Show question and start</strong>
                    : you get a short time to read and think, then recording starts on its own. Talk as you would to an interviewer in the room.
                  </li>
                  <li>
                    Answer in your own words. Don’t read from notes, another screen or an AI tool — the team watches every video, and answers that sound read
                    out are flagged.
                  </li>
                  <li>Use Chrome or Edge on a laptop, in a quiet, well-lit place. Your answers are watched by the CodeWalnut team and reviewed with the help of AI.</li>
                  {!speechRecognition() && <li><strong>This browser can’t write down speech — please switch to Chrome or Edge.</strong></li>}
                </ul>
                <div className="stack" style={{ gap: 6 }}>
                  {stream ? (
                    <VideoPreview stream={stream} />
                  ) : (
                    <div>
                      <Button variant="secondary" onClick={() => void camera()}>
                        Check camera and microphone
                      </Button>
                    </div>
                  )}
                  {cameraError && (
                    <div role="alert" className="alert alert-error">
                      {cameraError}
                    </div>
                  )}
                </div>
              </div>
            )}
            <ul>
              <li>
                {intro.questionCount} questions, <strong>{intro.durationMinutes} minutes</strong>.
              </li>
              <li>The timer starts when you click Start and keeps running if you close the page.</li>
              <li>Your answers are saved as you go. When time runs out, what you’ve answered is submitted.</li>
              <li>Please work on your own, without help or AI tools.</li>
              {hasCoding && (
                <li>
                  Coding questions: write a program that reads the input and prints the answer. Use “Run on samples” to check your code (a
                  limited number of times); after you submit it’s also checked against hidden tests.
                </li>
              )}
              <li>Due by {new Date(intro.dueAt).toLocaleString()}.</li>
            </ul>
            {intro.status === 'SENT' ? (
              <div>
                {isInterview && <HonestyCheck onChange={setHonest} />}
                <Button disabled={isInterview && !honest} onClick={() => void onStart()} style={{ marginTop: 10 }}>
                  {isInterview ? 'Start the interview' : 'Start the test'}
                </Button>
              </div>
            ) : (
              <p className="alert alert-info">
                {intro.status === 'EXPIRED'
                  ? 'This test is past its due date. Message the CodeWalnut team from your applications page if you need more time.'
                  : 'This test is no longer open.'}
              </p>
            )}
          </Card>
        )}
        {taking && (
          <>
            <Card className="stack" style={{ gap: 8 }}>
              <div>
                <strong>{taking.test.title}</strong>{' '}
                <span className="muted">
                  · {answered} of {taking.questions.length} answered
                </span>
              </div>
              {isInterview && (
                <>
                  <ol className="phase-steps" aria-label="Interview phases">
                    {phases.map((p, i) => (
                      <li key={p} className={i === phaseIndex ? 'current' : i < phaseIndex ? 'done' : ''} aria-current={i === phaseIndex ? 'step' : undefined}>
                        {i + 1}. {sectionTitle(p)}
                      </li>
                    ))}
                  </ol>
                  {!stream && (
                    <div className="row" style={{ gap: 8 }}>
                      <span className="muted">Your camera is off.</span>
                      <Button size="sm" variant="secondary" onClick={() => void camera()}>
                        Turn on camera and microphone
                      </Button>
                    </div>
                  )}
                  {cameraError && (
                    <div role="alert" className="alert alert-error">
                      {cameraError}
                    </div>
                  )}
                  {warning && (
                    <div role="alert" className="alert alert-error">
                      {warning}
                    </div>
                  )}
                </>
              )}
            </Card>
            {shown.map((q, index) => {
              const value = answers[q.id] ?? []
              const newSection = q.section && q.section !== shown[index - 1]?.section
              return (
                <div key={q.id} className="stack" style={{ gap: 8 }}>
                {newSection && <h2 className="section-heading">{sectionTitle(q.section, (c) => CATEGORY_LABEL[c] ?? c)}</h2>}
                <Card className="stack" aria-label={`Question ${q.position}`} role="group">
                  <div className="row" style={{ justifyContent: 'space-between' }}>
                    <strong>Question {q.position}</strong>
                    <span className="muted" style={{ fontSize: 13 }}>
                      {q.kind === 'VIDEO' ? 'Spoken answer' : q.kind === 'WRITTEN' ? 'Short written answer' : `${q.points} point${q.points === 1 ? '' : 's'}`}
                      {q.kind === 'MULTI_CHOICE' ? ' · choose all that apply' : ''}
                    </span>
                  </div>
                  {q.hidden ? (
                    <div className="muted">🔒 Hidden until you start it</div>
                  ) : (
                    <div style={{ whiteSpace: 'pre-wrap' }}>{q.prompt}</div>
                  )}
                  {q.figure && <Figure figure={q.figure} />}
                  {q.code && <pre className="test-code">{q.code}</pre>}
                  {q.kind === 'CODING' && q.coding ? (
                    <CodingQuestion
                      testId={id}
                      questionId={q.id}
                      position={q.position}
                      spec={q.coding}
                      value={value}
                      onChange={(v) => answer(q.id, v)}
                      onPaste={pasted}
                    />
                  ) : q.kind === 'VIDEO' ? (
                    <VideoAnswer
                      testId={id}
                      questionId={q.id}
                      position={q.position}
                      maxSeconds={q.maxSeconds ?? 120}
                      stream={stream}
                      value={value}
                      busy={recording}
                      hidden={q.hidden ?? false}
                      revealedAt={q.revealedAt ?? null}
                      thinkSeconds={taking.thinkSeconds ?? 0}
                      takesLeft={q.takesLeft ?? null}
                      onRevealed={(r) => {
                        setWarning(r.warning)
                        setTaking((t) =>
                          t && {
                            ...t,
                            questions: t.questions.map((x) =>
                              x.id === r.questionId ? { ...x, prompt: r.prompt, code: r.code, hidden: false, revealedAt: r.revealedAt, takesLeft: r.takesLeft } : x,
                            ),
                          },
                        )
                      }}
                      onRecording={setRecording}
                      onSaved={(videoId, transcript) => setAnswers((a) => ({ ...a, [q.id]: [videoId, transcript] }))}
                    />
                  ) : q.kind === 'WRITTEN' ? (
                    q.section === 'TECHNICAL' ? (
                      // A coding answer: typed, reviewed by people and the AI, not run.
                      <textarea
                        className="input code-answer"
                        rows={14}
                        spellCheck={false}
                        aria-label={`Answer to question ${q.position}`}
                        placeholder="Write your Java code here"
                        value={value[0] ?? ''}
                        maxLength={8000}
                        onPaste={(e) => pasted(e.clipboardData.getData('text').length)}
                        onKeyDown={(e) => {
                          // Tab indents instead of leaving the box.
                          if (e.key !== 'Tab') return
                          e.preventDefault()
                          const t = e.currentTarget
                          const next = t.value.slice(0, t.selectionStart) + '    ' + t.value.slice(t.selectionEnd)
                          const at = t.selectionStart + 4
                          answer(q.id, [next])
                          requestAnimationFrame(() => t.setSelectionRange(at, at))
                        }}
                        onChange={(e) => answer(q.id, [e.target.value])}
                      />
                    ) : (
                      <textarea
                        className="input"
                        rows={2}
                        aria-label={`Answer to question ${q.position}`}
                        value={value[0] ?? ''}
                        maxLength={2000}
                        onChange={(e) => answer(q.id, [e.target.value])}
                      />
                    )
                  ) : q.kind === 'SHORT_ANSWER' ? (
                    <input
                      className="input"
                      aria-label={`Answer to question ${q.position}`}
                      value={value[0] ?? ''}
                      maxLength={500}
                      onChange={(e) => answer(q.id, [e.target.value])}
                    />
                  ) : q.optionFigures ? (
                    <div className="option-figures" role="radiogroup" aria-label={`Options for question ${q.position}`}>
                      {q.optionFigures.map((f, i) => (
                        <label key={i} className={`option-figure${value.includes(String(i)) ? ' selected' : ''}`}>
                          <Figure figure={f} small alt={q.options[i]} />
                          <span className="row" style={{ gap: 6 }}>
                            <input
                              type={q.kind === 'SINGLE_CHOICE' ? 'radio' : 'checkbox'}
                              name={q.id}
                              aria-label={q.options[i]}
                              checked={value.includes(String(i))}
                              onChange={(e) =>
                                answer(
                                  q.id,
                                  q.kind === 'SINGLE_CHOICE'
                                    ? [String(i)]
                                    : e.target.checked
                                      ? [...value, String(i)]
                                      : value.filter((v) => v !== String(i)),
                                )
                              }
                            />
                            {String.fromCharCode(65 + i)}
                          </span>
                        </label>
                      ))}
                    </div>
                  ) : (
                    <div className="stack" style={{ gap: 6 }}>
                      {q.options.map((o, i) => (
                        <label key={i} className="row" style={{ gap: 8, flexWrap: 'nowrap', alignItems: 'flex-start' }}>
                          <input
                            type={q.kind === 'SINGLE_CHOICE' ? 'radio' : 'checkbox'}
                            name={q.id}
                            checked={value.includes(String(i))}
                            onChange={(e) =>
                              answer(
                                q.id,
                                q.kind === 'SINGLE_CHOICE'
                                  ? [String(i)]
                                  : e.target.checked
                                    ? [...value, String(i)]
                                    : value.filter((v) => v !== String(i)),
                              )
                            }
                          />
                          <span className="test-option">{o}</span>
                        </label>
                      ))}
                    </div>
                  )}
                </Card>
                </div>
              )
            })}
            <div className="row">
              {isInterview && phaseIndex > 0 && (
                <Button variant="secondary" disabled={recording} onClick={() => setPhaseIndex((i) => i - 1)}>
                  ← Back
                </Button>
              )}
              {lastPhase ? (
                <Button onClick={confirmSubmit}>{isInterview ? 'Submit the interview' : 'Submit'}</Button>
              ) : (
                <Button
                  disabled={recording}
                  onClick={() => {
                    void flush()
                    setPhaseIndex((i) => i + 1)
                    window.scrollTo(0, 0)
                  }}
                >
                  Next: {sectionTitle(phases[phaseIndex + 1])} →
                </Button>
              )}
              {isInterview && recording && (
                <span className="muted" style={{ fontSize: 13 }}>
                  Finish the current answer (or upload it again) to continue.
                </span>
              )}
            </div>
          </>
        )}
        {done && (
          <Card className="stack">
            <h1 style={{ margin: 0 }}>Thank you!</h1>
            <p style={{ margin: 0 }}>
              Your <strong>{done.title}</strong> {done.category === 'INTERVIEW' ? '' : 'test '}for {done.jobTitle} has been submitted. The CodeWalnut team will get back
              to you.
            </p>
            <div>
              <Link to="/" className="btn btn-secondary">
                Back to my applications
              </Link>
            </div>
          </Card>
        )}
      </main>
    </div>
  )
}
