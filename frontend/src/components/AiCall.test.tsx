import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { TakeTestPage } from '../pages/TakeTestPage'
import { fakeFetch } from '../test/fakeFetch'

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
    vi.stubGlobal('navigator', { ...navigator, mediaDevices: { getUserMedia: vi.fn(async () => ({ getTracks: () => [{ stop: vi.fn() }] })) } })
    vi.stubGlobal('MediaRecorder', FakeRecorder)
    vi.stubGlobal('webkitSpeechRecognition', FakeRecognition)
    render(
      <MemoryRouter initialEntries={['/tests/c1']}>
        <Routes>
          <Route path="/tests/:id" element={<TakeTestPage />} />
        </Routes>
      </MemoryRouter>,
    )
    await userEvent.click(await screen.findByRole('button', { name: '📞 Start the call' }))
    expect(await screen.findByText('Hi Kavya, please introduce yourself.')).toBeInTheDocument()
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
    expect(screen.getByRole('button', { name: '📞 Start the call' })).toBeDisabled()
  })
})
