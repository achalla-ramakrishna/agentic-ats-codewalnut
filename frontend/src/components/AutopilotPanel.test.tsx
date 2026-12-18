import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { AutopilotView } from '../api/autopilot'
import { fakeFetch } from '../test/fakeFetch'
import { AutopilotPanel } from './AutopilotPanel'

const view = (over: Partial<AutopilotView> = {}): AutopilotView => ({
  jobId: 'j1',
  rules: {
    enabled: false, resumeMin: 60, chatMin: 70, interviewMin: 70, rejectBelow: 40, coffeeChat: true, aiInterview: true, needReviewer: true, reviewers: [],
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
      { path: '/jobs/j1/autopilot', body: view() },
    ])
    render(<AutopilotPanel jobId="j1" />)
    expect(await screen.findByText('hiring@x')).toBeInTheDocument()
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
    expect(JSON.parse(String(put?.[1]?.body))).toMatchObject({ enabled: true, skillMap: [{ skill: 'Java', email: 'dhaval@x' }], reviewers: ['kaiser@x'], notifyEmails: ['me@x'], evaluationTo: ['me@x'], hireTo: ['angel@x', 'nattu@x'] })

    await userEvent.click(screen.getByRole('button', { name: 'Send rejection' }))
    expect(await screen.findByText('Sent Ravi Sample a soft rejection.')).toBeInTheDocument()
  })
})
