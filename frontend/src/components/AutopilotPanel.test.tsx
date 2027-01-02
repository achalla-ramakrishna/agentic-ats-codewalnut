import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { AutopilotView } from '../api/autopilot'
import { fakeFetch } from '../test/fakeFetch'
import { AutopilotPanel } from './AutopilotPanel'

const view = (over: Partial<AutopilotView> = {}): AutopilotView => ({
  jobId: 'j1',
  rules: {
    enabled: false, fixedProcess: false, resumeMin: 60, chatMin: 70, interviewMin: 70, rejectBelow: 40, coffeeChat: true, aiInterview: true, needReviewer: true, reviewers: [],
    codingTemplate: null, codingRevision: 'main', codingReviewer: null, interviewers: [], skillMap: [], fallbackInterviewer: null, schedulerEmail: null, interviewMinutes: 45, interviewersPerInterview: 1, pickBySkill: true, remindAfterDays: 2,
    rejectEnabled: true, rejectAsk: true, notifyEmails: ['me@x'], evaluationTo: ['me@x'], hireTo: [],
  },
  ownerEmail: 'me@x', accountEmail: 'hiring@x', canConnect: true, lastRun: null,
  proposals: [{ id: 'p1', applicationId: 'a1', candidateName: 'Ravi Sample', kind: 'REJECT', label: '✉️ Soft rejection', status: 'PROPOSED',
    detail: 'Proposed: Coffee Chat score 20', createdAt: '2026-12-18T10:00:00Z' }],
  activity: [{ id: 'x1', applicationId: 'a2', candidateName: 'Asha Sample', kind: 'SEND_COFFEE_CHAT', label: '☕ Coffee Chat sent',
    status: 'DONE', detail: 'Sent the AI Coffee Chat', createdAt: '2026-12-18T09:00:00Z' }],
  ...over,
})

describe('Hiring Autopilot (PIPE-43)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('turns on with interviewers, shows its log, and sends a proposed soft rejection', async () => {
    const fetchMock = fakeFetch([
      { path: '/hands-on/interviewers', body: [{ name: 'Dhaval', email: 'dhaval@x' }] },
      { path: '/ai-reviews/reviewers', body: [{ name: 'Kaiser', email: 'kaiser@x', toReview: 2, reviewed: 5 }] },
      { path: '/interviewers', body: [{ name: 'Dhaval', email: 'dhaval@x', skills: ['Java', 'Spring Boot'], matches: ['Java'], upcoming: 1 }] },
      { path: '/autopilot/actions/p1/approve', method: 'POST', status: 204 },
      { path: '/jobs/j1/autopilot', method: 'PUT', body: view({ rules: { ...view().rules, enabled: true, skillMap: [{ skill: 'Java', email: 'dhaval@x' }] } }) },
      { path: '/jobs/j1/autopilot/preview', body: { doing: [], emails: 0, perDay: 200, rules: [] } },
      { path: '/jobs/j1/autopilot', body: view() },
    ])
    render(<AutopilotPanel jobId="j1" />)
    expect(await screen.findByText('hiring@x')).toBeInTheDocument()
    await userEvent.click(screen.getByText('Older Autopilot'))
    expect(screen.getByText('Asha Sample')).toBeInTheDocument()
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Autopilot on or off' }), 'on')
    await userEvent.click(screen.getByRole('button', { name: '+ Add reviewer' }))
    await screen.findByRole('option', { name: /Kaiser/ })
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Reviewer 1' }), 'kaiser@x')
    await userEvent.click(screen.getByRole('button', { name: '+ Add skill' }))
    await userEvent.type(screen.getByRole('textbox', { name: 'Skill 1' }), 'Java')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Interviewer for skill 1' }), 'dhaval@x')
    await userEvent.type(screen.getByRole('textbox', { name: 'If hire, also send to' }), 'angel@x, nattu@x')
    await userEvent.click(screen.getByRole('button', { name: 'Save rules' }))
    expect(await screen.findByText(/The Autopilot is on/)).toBeInTheDocument()
    const put = fetchMock.mock.calls.find(([, i]) => i?.method === 'PUT')
    expect(JSON.parse(String(put?.[1]?.body))).toMatchObject({ enabled: true, fixedProcess: false, skillMap: [{ skill: 'Java', email: 'dhaval@x' }], reviewers: ['kaiser@x'], notifyEmails: ['me@x'], evaluationTo: ['me@x'], hireTo: ['angel@x', 'nattu@x'] })

    await userEvent.click(screen.getByRole('button', { name: 'Send rejection' }))
    expect(await screen.findByText('Sent Ravi Sample a soft rejection.')).toBeInTheDocument()
  })
})

describe('Scout runs the hiring process (INT-61)', () => {
  afterEach(() => vi.unstubAllGlobals())
  const preview = {
    doing: [
      { kind: 'SEND_AI_INTERVIEW', label: 'Send the AI interview', who: ['Asha', 'Ravi', 'Omar', 'Nora', 'Cara', 'Ivan', 'Hanna'].map((n) => ({ applicationId: `a-${n}`, name: n, why: null })) },
      { kind: 'HOLD', label: 'Put on hold', who: [{ applicationId: 'a-Lena', name: 'Lena', why: 'AI interview 44, below 60' }] },
    ],
    emails: 7, perDay: 200,
    rules: [{ step: 'RESUME', text: '50% or more goes on. At most 7 days.' }, { step: 'AI_INTERVIEW', text: '60 or more passes. At most 3 days.' }],
  }
  const show = (v: AutopilotView, agree = true) => {
    vi.stubGlobal('confirm', vi.fn(() => agree))
    const mock = fakeFetch([
      { path: '/jobs/j1/autopilot/preview', body: preview },
      { path: '/jobs/j1/autopilot', method: 'PUT', body: v },
      { path: '/jobs/j1/autopilot', body: v },
    ])
    render(<MemoryRouter><AutopilotPanel jobId="j1" /></MemoryRouter>)
    return { mock, puts: () => mock.mock.calls.filter(([, i]) => i?.method === 'PUT').map(([, i]) => JSON.parse(String(i?.body))) }
  }

  it('shows the rules and what it would do before it is on, and turns on only when you agree', async () => {
    const { puts } = show(view())
    const rules = await screen.findByRole('list', { name: 'The rules' })
    expect(within(rules).getAllByRole('listitem').map((l) => l.textContent)).toEqual([
      'Step 1 - Résumé check50% or more goes on. At most 7 days.', 'Step 2 - AI interview60 or more passes. At most 3 days.'])
    expect(screen.getByText('What Scout would do now')).toBeInTheDocument()
    expect(screen.getByText(/^Send the AI interview/)).toHaveTextContent('Send the AI interview: 7 Asha, Ravi, Omar, Nora, Cara and 2 more')
    // Everyone is in the list, with the reason and a way to look before saying yes.
    await userEvent.click(screen.getByText(/^Put on hold/))
    const held = screen.getByRole('list', { name: 'Put on hold' })
    expect(held).toHaveTextContent('Lena AI interview 44, below 60')
    expect(within(held).getByRole('link', { name: 'Lena' })).toHaveAttribute('href', '/candidates/a-Lena')
    expect(screen.getByRole('link', { name: 'Hanna', hidden: true })).toBeInTheDocument()
    expect(screen.getByText(/7 emails to candidates, at most 200 a day/)).toBeInTheDocument()
    expect(puts()).toEqual([])
    await userEvent.click(screen.getByRole('button', { name: 'Turn Scout on' }))
    expect(await screen.findByText(/Scout is on/)).toBeInTheDocument()
    expect(puts()).toEqual([expect.objectContaining({ enabled: true, fixedProcess: true })])
  })

  it('stays off when you don’t agree, and can’t start without an account to send from', async () => {
    const { puts } = show(view(), false)
    await userEvent.click(await screen.findByRole('button', { name: 'Turn Scout on' }))
    expect(puts()).toEqual([])
    cleanup()
    show(view({ accountEmail: null }))
    await screen.findByRole('list', { name: 'The rules' })
    expect(screen.getByRole('button', { name: 'Turn Scout on' })).toBeDisabled()
    expect(screen.getByText('Connect the account it sends from first.')).toBeInTheDocument()
  })

  it('hides the older rules while it is on, and turns off at once', async () => {
    const { puts } = show(view({ rules: { ...view().rules, enabled: true, fixedProcess: true } }))
    await screen.findByText('What Scout does next')
    expect(screen.queryByText('Older Autopilot')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Turn Scout off' }))
    expect(await screen.findByText('Scout is off. Nothing goes out by itself.')).toBeInTheDocument()
    expect(puts()).toEqual([expect.objectContaining({ enabled: false, fixedProcess: false })])
  })
})
