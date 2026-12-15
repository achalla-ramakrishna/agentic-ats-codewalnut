import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { answerCall, getCall, startCall, type CallQuestion, type CallState } from '../api/aiCalls'
import type { MyTest } from '../api/assessments'
import { HonestyCheck } from './HonestyCheck'
import { SignedOutNotice, isSignedOut } from './SignedOut'
import { Button, Card } from './ui'
import { clock, recordingType, speechRecognition, type Recognition } from './VideoAnswer'

/** Calls are audio only (about 0.25 MB a minute): Opus in WebM (Chrome, Edge), else MP4 audio. */
function audioType(): string | undefined {
  if (typeof MediaRecorder === 'undefined') return undefined
  return ['audio/webm;codecs=opus', 'audio/webm', 'audio/mp4'].find((t) => MediaRecorder.isTypeSupported(t))
}

type Phase = 'intro' | 'starting' | 'speaking' | 'listening' | 'sending' | 'error' | 'done'

/** The longest a single answer may run; the page moves on by itself after this. */
const MAX_ANSWER_SECONDS = 180

let speechRun = 0

/** Stops the voice at once (the candidate chose to start answering). */
function stopSpeaking() {
  speechRun++
  window.speechSynthesis?.cancel()
}

/** The browser's voices, which Chrome loads a moment after the page opens. */
function voices(synth: SpeechSynthesis): Promise<SpeechSynthesisVoice[]> {
  const now = synth.getVoices()
  if (now.length > 0) return Promise.resolve(now)
  return new Promise((resolve) => {
    const done = () => resolve(synth.getVoices())
    synth.addEventListener('voiceschanged', done, { once: true })
    window.setTimeout(done, 1500)
  })
}

// Kept so the browser doesn't drop an utterance before it ends (a Chrome bug).
const speaking: SpeechSynthesisUtterance[] = []

/**
 * Reads the text aloud with the browser's voice (free), sentence by sentence: Chrome cuts off long utterances and
 * drops one spoken right after a cancel. Resolves when it has finished, when stopped, or at once without a voice.
 */
async function speak(text: string): Promise<void> {
  const synth = typeof window !== 'undefined' ? window.speechSynthesis : undefined
  if (!synth || typeof SpeechSynthesisUtterance === 'undefined') return
  const run = ++speechRun
  synth.cancel()
  const all = await voices(synth)
  const voice =
    all.find((v) => v.lang === 'en-IN') ?? all.find((v) => v.lang.startsWith('en-GB')) ?? all.find((v) => v.lang.startsWith('en')) ?? null
  const parts = text.match(/[^.!?]+[.!?]*\s*/g) ?? [text]
  await new Promise((r) => window.setTimeout(r, 150))
  for (const part of parts) {
    if (run !== speechRun || !part.trim()) continue
    await new Promise<void>((resolve) => {
      let finished = false
      const end = () => {
        if (!finished) {
          finished = true
          speaking.splice(speaking.indexOf(u), 1)
          resolve()
        }
      }
      const u = new SpeechSynthesisUtterance(part.trim())
      if (voice) {
        u.voice = voice
        u.lang = voice.lang
      }
      u.rate = 1
      u.onend = end
      u.onerror = end
      speaking.push(u)
      // Some browsers never fire onend: move on after a generous estimate of the reading time.
      window.setTimeout(end, 3000 + part.length * 90)
      synth.resume()
      synth.speak(u)
    })
  }
}

/**
 * A 15-minute live AI call (AINT-29): the AI speaks each question, the candidate answers out loud (recorded, with
 * the browser's speech-to-text), and the AI chooses the next question from the answer. No scheduling: the candidate
 * starts it from their link before the due date.
 */
export function AiCall({ test }: { test: MyTest }) {
  const tech = test.format === 'TECH_CALL'
  const name = tech ? '🧠 AI Tech Interview' : '☕ AI Coffee Chat'
  const [call, setCall] = useState<CallState | null>(null)
  const [phase, setPhase] = useState<Phase>('intro')
  const [stream, setStream] = useState<MediaStream | null>(null)
  const [heard, setHeard] = useState('')
  const [left, setLeft] = useState(test.durationMinutes * 60)
  const [answerSeconds, setAnswerSeconds] = useState(0)
  const [error, setError] = useState<string | null>(null)
  const [signedOut, setSignedOut] = useState(false)
  const [cameraOff, setCameraOff] = useState(false)
  const [honest, setHonest] = useState(false)
  const preview = useRef<HTMLVideoElement | null>(null)
  // The microphone stream for handlers created on earlier renders (recorder callbacks), which can't see newer state.
  const streamRef = useRef<MediaStream | null>(null)
  const recorder = useRef<MediaRecorder | null>(null)
  const chunks = useRef<Blob[]>([])
  const recognition = useRef<Recognition | null>(null)
  const finalText = useRef('')
  const answerStarted = useRef(0)
  const current = useRef<CallQuestion | null>(null)
  const pending = useRef<{ turnId: string; transcript: string; seconds: number; blob: Blob | null } | null>(null)
  const canTranscribe = speechRecognition() !== null

  useEffect(() => {
    getCall(test.id)
      .then((c) => {
        setCall(c)
        setLeft(c.secondsLeft)
        if (c.done) setPhase('done')
      })
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not open the call'))
  }, [test.id])

  // The clock, once the call has started.
  useEffect(() => {
    if (!call || call.status !== 'STARTED' || phase === 'done' || phase === 'intro') return
    const t = window.setInterval(() => setLeft((s) => Math.max(0, s - 1)), 1000)
    return () => window.clearInterval(t)
  }, [call, phase])

  // How long the current answer has run; moves on by itself at the limit.
  useEffect(() => {
    if (phase !== 'listening') return
    const t = window.setInterval(() => {
      const s = (Date.now() - answerStarted.current) / 1000
      setAnswerSeconds(s)
      if (s >= MAX_ANSWER_SECONDS) stopAnswer()
    }, 500)
    return () => window.clearInterval(t)
    // stopAnswer only reads refs
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [phase])

  // Microphone off and voice quiet when the call ends or the page closes.
  useEffect(() => {
    if (!stream) return
    return () => stream.getTracks().forEach((t) => t.stop())
  }, [stream])
  useEffect(() => () => {
    window.speechSynthesis?.cancel()
    recognition.current?.stop()
    if (recorder.current?.state === 'recording') recorder.current.stop()
  }, [])

  // Like the AI interview (AINT-35): camera and microphone, the candidate sees themselves.
  async function microphone(): Promise<MediaStream | null> {
    if (stream) return stream
    let s: MediaStream | null = null
    try {
      s = await navigator.mediaDevices.getUserMedia({
        audio: true,
        video: { width: { ideal: 640 }, height: { ideal: 360 }, frameRate: { ideal: 15 } },
      })
    } catch {
      try {
        s = await navigator.mediaDevices.getUserMedia({ audio: true })
        setCameraOff(true)
      } catch {
        setError('We couldn’t use your camera and microphone. Allow them for this site in the browser’s address bar, then try again.')
        return null
      }
    }
    streamRef.current = s
    setStream(s)
    return s
  }

  // Show the candidate their own camera.
  useEffect(() => {
    if (preview.current && stream && preview.current.srcObject !== stream) preview.current.srcObject = stream
  })

  function answerNow() {
    stopSpeaking()
  }

  const ask = useCallback(async (q: CallQuestion, s: MediaStream) => {
    current.current = q
    setHeard('')
    setPhase('speaking')
    await speak(q.question)
    startAnswer(s)
    // startAnswer only uses refs and setters
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function begin() {
    setError(null)
    const s = await microphone()
    if (!s) return
    setPhase('starting')
    try {
      const c = await startCall(test.id, honest)
      setCall(c)
      setLeft(c.secondsLeft)
      if (c.done || !c.current) {
        setPhase('done')
        return
      }
      void ask(c.current, s)
    } catch (e) {
      setPhase('intro')
      setError(e instanceof Error ? e.message : 'Could not start the call')
    }
  }

  function startAnswer(s: MediaStream) {
    finalText.current = ''
    chunks.current = []
    answerStarted.current = Date.now()
    setAnswerSeconds(0)
    const video = s.getVideoTracks().length > 0
    const type = video ? recordingType() : audioType()
    try {
      // Video at a low rate (about 2 MB a minute), or voice only when there's no camera.
      const rec = new MediaRecorder(s, video
        ? { mimeType: type, videoBitsPerSecond: 250_000, audioBitsPerSecond: 32_000 }
        : { mimeType: type, audioBitsPerSecond: 32_000 })
      rec.ondataavailable = (e) => {
        if (e.data.size > 0) chunks.current.push(e.data)
      }
      rec.onstop = () => {
        const q = current.current
        if (!q) return
        pending.current = {
          turnId: q.turnId,
          transcript: finalText.current,
          seconds: (Date.now() - answerStarted.current) / 1000,
          blob: new Blob(chunks.current, { type: rec.mimeType || type || 'audio/webm' }),
        }
        void send()
      }
      recorder.current = rec
      rec.start(1000)
    } catch {
      recorder.current = null // no recording in this browser: the transcript still goes
    }
    const Ctor = speechRecognition()
    if (Ctor) {
      const r = new Ctor()
      r.lang = 'en-IN'
      r.continuous = true
      r.interimResults = true
      r.onresult = (e) => {
        let interim = ''
        for (let i = e.resultIndex; i < e.results.length; i++) {
          const text = e.results[i][0].transcript
          if (e.results[i].isFinal) finalText.current = `${finalText.current} ${text}`.trim()
          else interim += text
        }
        setHeard(`${finalText.current} ${interim}`.trim())
      }
      // Chrome stops listening after a pause; carry on while the answer runs.
      r.onend = () => {
        if (recognition.current === r) {
          try {
            r.start()
          } catch {
            // already restarting
          }
        }
      }
      r.onerror = () => undefined
      recognition.current = r
      try {
        r.start()
      } catch {
        recognition.current = null
      }
    }
    setPhase('listening')
  }

  function stopAnswer() {
    const r = recognition.current
    recognition.current = null
    r?.stop()
    setPhase('sending')
    // Give the speech engine a moment to finish the last sentence before the recording closes.
    window.setTimeout(() => {
      if (recorder.current?.state === 'recording') {
        recorder.current.stop()
      } else {
        const q = current.current
        if (!q) return
        pending.current = { turnId: q.turnId, transcript: finalText.current, seconds: (Date.now() - answerStarted.current) / 1000, blob: null }
        void send()
      }
    }, 700)
  }

  async function send() {
    const p = pending.current
    if (!p) return
    setPhase('sending')
    setError(null)
    try {
      const next = await answerCall(test.id, p.turnId, p.transcript, p.seconds, p.blob)
      pending.current = null
      setSignedOut(false)
      setCall(next)
      setLeft(next.secondsLeft)
      if (next.done || !next.current) {
        setPhase('done')
        streamRef.current?.getTracks().forEach((t) => t.stop())
        if (next.closing) void speak(next.closing)
        return
      }
      if (streamRef.current) void ask(next.current, streamRef.current)
    } catch (e) {
      setSignedOut(isSignedOut(e))
      setError(`${e instanceof Error ? e.message : 'Could not send your answer.'} Your answer is kept — click Send again.`)
      setPhase('error')
    }
  }

  const q = call?.current ?? current.current
  if (phase === 'done') {
    return (
      <Card className="stack" style={{ gap: 10 }}>
        <h1 style={{ margin: 0 }}>Thank you!</h1>
        <p style={{ margin: 0 }}>{call?.closing ?? 'That’s everything for today. The team will review your answers and get back to you soon.'}</p>
        <Link to="/">Back to my applications</Link>
      </Card>
    )
  }
  if (phase === 'intro') {
    const resuming = call?.status === 'STARTED'
    return (
      <Card className="stack" style={{ gap: 10 }}>
        <h1 style={{ margin: 0 }}>{test.title}</h1>
        <p style={{ margin: 0 }}>{test.description}</p>
        <ul style={{ margin: 0, paddingLeft: 20 }}>
          <li>About {test.durationMinutes} minutes. The AI asks one question at a time, out loud, and listens to your answer.</li>
          <li>Answer in your own words, {tech ? 'and think out loud — it’s fine to take a moment before you answer.' : 'as you would over coffee with a person.'} When you’ve finished an answer, click <strong>Done — next question</strong>.</li>
          <li>Use Chrome or Edge on a laptop or desktop, with a camera and microphone, in a quiet place. Your answers are recorded on video, like a video interview.</li>
          <li>Each question is shown on screen and read aloud. Can’t hear it? Just read it and click <strong>Start answering</strong>.</li>
          <li>Your answers are recorded for the hiring team.</li>
        </ul>
        {!canTranscribe && (
          <div role="alert" className="alert alert-error">
            This browser can’t listen to your answers. Please open this link in Chrome or Edge on a laptop or desktop.
          </div>
        )}
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        {call && call.status !== 'SENT' && call.status !== 'STARTED' ? (
          <p className="muted" style={{ margin: 0 }}>This chat is no longer open.</p>
        ) : (
          <div>
            {!resuming && <HonestyCheck onChange={setHonest} />}
            <Button disabled={!canTranscribe || !call || (!resuming && !honest)} onClick={() => void begin()} style={{ marginTop: 10 }}>
              {tech ? (resuming ? '🧠 Continue the interview' : '🧠 Start the interview') : resuming ? '☕ Continue the chat' : '☕ Start the chat'}
            </Button>
          </div>
        )}
      </Card>
    )
  }
  return (
    <Card className="stack" style={{ gap: 12 }} aria-label={name.slice(name.indexOf(" ") + 1)}>
      <div className="row" style={{ justifyContent: 'space-between', gap: 12 }}>
        <strong>
          {name.slice(0, name.indexOf(' '))} {test.jobTitle} — {name.slice(name.indexOf(' ') + 1)}
        </strong>
        <span role="timer" aria-label="Time left" className={left < 60 ? 'test-timer low' : 'test-timer'}>
          {clock(left)}
        </span>
      </div>
      <div className="row" style={{ gap: 16, alignItems: 'flex-start', flexWrap: 'wrap' }}>
        <div className="stack" style={{ gap: 8, flex: '1 1 320px' }}>
          <span className="muted" style={{ fontSize: 13 }}>
            {phase === 'starting'
              ? 'Connecting…'
              : phase === 'speaking'
                ? '🔊 The interviewer is speaking…'
                : phase === 'listening'
                  ? `🎙️ Listening — ${clock(answerSeconds)}`
                  : phase === 'sending'
                    ? '…'
                    : ''}
            {q && phase !== 'starting' && ` · ${q.phaseLabel}`}
          </span>
          {q && phase !== 'starting' && (
            <p style={{ margin: 0, fontSize: 18, lineHeight: 1.4 }} aria-live="polite">
              {q.question}
            </p>
          )}
          {phase === 'speaking' && (
            <div>
              <Button onClick={answerNow}>Start answering</Button>
            </div>
          )}
          {phase === 'listening' && (
            <>
              <p className="muted" style={{ margin: 0, minHeight: 40 }} aria-label="What we heard">
                {heard || 'Start speaking whenever you’re ready…'}
              </p>
              <div className="row" style={{ gap: 8 }}>
                <Button onClick={stopAnswer}>Done — next question</Button>
                <Button variant="ghost" onClick={() => q && void speak(q.question)}>
                  🔁 Hear the question again
                </Button>
              </div>
            </>
          )}
          {phase === 'sending' && <p className="muted" style={{ margin: 0 }}>Thinking about your answer…</p>}
          {phase === 'error' && (
            <>
              {signedOut ? <SignedOutNotice retryLabel="Send again" /> : (
                <div role="alert" className="alert alert-error">
                  {error}
                </div>
              )}
              <div>
                <Button onClick={() => void send()}>Send again</Button>
              </div>
            </>
          )}
        </div>
        {stream && (
          <div className="stack" style={{ gap: 4, flex: '0 0 280px' }}>
            {cameraOff ? (
              <span className="muted" style={{ fontSize: 13 }} aria-label="Microphone">
                🎙️ {phase === 'listening' ? 'Recording your voice (no camera found)' : 'Microphone on (no camera found)'}
              </span>
            ) : (
              <>
                <video ref={preview} muted autoPlay playsInline aria-label="Your camera" style={{ width: 280, borderRadius: 8, background: '#000', transform: 'scaleX(-1)' }} />
                <span className="muted" style={{ fontSize: 13 }}>
                  {phase === 'listening' ? '🔴 Recording' : '🎥 Camera on'}
                </span>
              </>
            )}
          </div>
        )}
      </div>
    </Card>
  )
}
