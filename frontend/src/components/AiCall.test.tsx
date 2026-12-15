import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { TakeTestPage } from '../pages/TakeTestPage'
import { fakeFetch } from '../test/fakeFetch'

/** AINT-38: the candidate agrees to answer honestly; Start waits for it. */
async function agreeToAnswerHonestly() {
  const start = await screen.findByRole('group', { name: /will you answer honestly/ })
  for (const box of within(start).getAllByRole('checkbox')) await userEvent.click(box)
}


class FakeRecorder {
  static isTypeSupported = (t: string) => t === 'video/webm'
  mimeType = 'video/webm'
  state = 'inactive'
  ondataavailable: ((e: { data: Blob }) => void) | null = null
  onstop: (() => void) | null = null
  start() {
    this.state = 'recording'
  }
  stop() {
    this.state = 'inactive'
    this.ondataavailable?.({ data: new Blob(['webm'], { type: 'video/webm' }) })
    this.onstop?.()
  }
}

/** The browser's speech-to-text: hears one sentence as soon as it starts. */
class FakeRecognition {
  lang = ''
  continuous = false
  interimResults = false
  onresult: ((e: unknown) => void) | null = null
  onend: (() => void) | null = null
  onerror: (() => void) | null = null
  start() {
    setTimeout(() => this.onresult?.({ resultIndex: 0, results: [{ isFinal: true, 0: { transcript: 'I build React apps and Java APIs.' } }] }), 0)
  }
  stop() {}
}

const myCall = {
  id: 'c1', title: 'AI call (15 min) — Front End Engineer Intern', category: 'INTERVIEW', description: 'A 15-minute call.',
  jobTitle: 'Front End Engineer Intern', questionCount: 0, durationMinutes: 15, status: 'SENT', dueAt: '2026-12-20T00:00:00Z',
  startedAt: null, deadlineAt: null, submittedAt: null, format: 'CALL',
}
const state = (extra: object) => ({
  inviteId: 'c1', title: myCall.title, jobTitle: myCall.jobTitle, status: 'STARTED', minutes: 15, secondsLeft: 900, asked: 1,
  current: null, done: false, closing: null, ...extra,
})

describe('15-minute live AI call (AINT-29)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('asks a question, listens, sends what it heard with the recording, and ends with a thank-you', { timeout: 20000 }, async () => {
    const fetchMock = fakeFetch([
      { path: '/candidate/calls/c1/start', method: 'POST', body: state({ current: { turnId: 't1', position: 1, phase: 'INTRO', phaseLabel: 'Introduction', question: 'Hi Kavya, please introduce yourself.' } }) },
      { path: '/candidate/calls/c1/answer', method: 'POST', body: state({ status: 'SUBMITTED', done: true, closing: 'Thank you, that’s everything for today.' }) },
      { path: '/candidate/calls/c1', body: state({ status: 'SENT', secondsLeft: 900, asked: 0 }) },
      { path: '/candidate/tests', body: [myCall] },
    ])
    const getUserMedia = vi.fn(async () => ({ getTracks: () => [{ stop: vi.fn() }], getVideoTracks: () => [{}] }))
    vi.stubGlobal('navigator', { ...navigator, mediaDevices: { getUserMedia } })
    vi.stubGlobal('MediaRecorder', FakeRecorder)
    vi.stubGlobal('webkitSpeechRecognition', FakeRecognition)
    // A voice that never finishes on its own (what candidates hit): "Start answering" must not wait for it.
    const queued: { onerror: (() => void) | null; text: string }[] = []
    class FakeUtterance {
      onend: (() => void) | null = null
      onerror: (() => void) | null = null
      voice: unknown = null
      lang = ''
      rate = 1
      text: string
      constructor(text: string) {
        this.text = text
      }
    }
    const synth = {
      getVoices: () => [{ lang: 'en-IN' }],
      addEventListener: vi.fn(),
      resume: vi.fn(),
      speak: vi.fn((u: FakeUtterance) => queued.push(u)),
      cancel: vi.fn(() => queued.splice(0).forEach((u) => u.onerror?.())),
    }
    vi.stubGlobal('SpeechSynthesisUtterance', FakeUtterance)
    vi.stubGlobal('speechSynthesis', synth)
    render(
      <MemoryRouter initialEntries={['/tests/c1']}>
        <Routes>
          <Route path="/tests/:id" element={<TakeTestPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await agreeToAnswerHonestly()
    await userEvent.click(await screen.findByRole('button', { name: '☕ Start the chat' }))
    expect(await screen.findByText('Hi Kavya, please introduce yourself.')).toBeInTheDocument()
    // Camera and microphone, like the AI interview, with the candidate's own picture (AINT-35).
    expect(getUserMedia).toHaveBeenCalledWith(expect.objectContaining({ audio: true, video: expect.anything() }))
    expect(screen.getByLabelText('Your camera')).toBeInTheDocument()
    await waitFor(() => expect(synth.speak).toHaveBeenCalled())
    expect(synth.speak.mock.calls[0][0].text).toBe('Hi Kavya, please introduce yourself.')
    await userEvent.click(screen.getByRole('button', { name: 'Start answering' }))
    expect(await screen.findByText('I build React apps and Java APIs.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Done — next question' }))
    expect(await screen.findByText('Thank you!', {}, { timeout: 4000 })).toBeInTheDocument()
    expect(screen.getByText('Thank you, that’s everything for today.')).toBeInTheDocument()
    const sent = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/candidate/calls/c1/answer'))!
    const body = sent[1]!.body as FormData
    expect(body.get('turnId')).toBe('t1')
    expect(body.get('transcript')).toBe('I build React apps and Java APIs.')
    expect(body.get('file')).toBeInstanceOf(Blob)
  })

  it('asks for Chrome or Edge when the browser can’t listen', async () => {
    fakeFetch([
      { path: '/candidate/calls/c1', body: state({ status: 'SENT', asked: 0 }) },
      { path: '/candidate/tests', body: [myCall] },
    ])
    render(
      <MemoryRouter initialEntries={['/tests/c1']}>
        <Routes>
          <Route path="/tests/:id" element={<TakeTestPage />} />
        </Routes>
      </MemoryRouter>,
    )
    expect(await screen.findByText(/This browser can’t listen to your answers/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '☕ Start the chat' })).toBeDisabled()
  })
})
