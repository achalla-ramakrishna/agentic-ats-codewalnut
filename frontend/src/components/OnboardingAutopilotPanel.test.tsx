import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { OnboardingAutopilotPanel as Panel } from '../api/onboardingAutopilot'
import { fakeFetch } from '../test/fakeFetch'
import { OnboardingAutopilotPanel } from './OnboardingAutopilotPanel'

const panel: Panel = {
  rules: {
    enabled: false,
    remindBeforeDays: 2,
    escalateAfterDays: 2,
    escalateTo: [],
    nudgeNewHire: true,
    approvalAfterHours: 24,
    inductionFollowup: true,
    day1Days: 2,
    notifyEmails: ['hr@codewalnut.test'],
    followUpDays: 1,
  },
  ownerEmail: 'hr@codewalnut.test',
  account: 'hiring-bot@codewalnut.test',
  recent: [
    {
      id: 'a1', packetId: 'p1', newHireName: 'Meera', kind: 'REMIND_OWNER', label: 'Reminded a task owner', status: 'DONE',
      detail: 'Reminded Priya: Laptop (due Fri 8 Jan)', createdAt: '2026-12-18T05:00:00Z',
    },
  ],
}

describe('OnboardingAutopilotPanel (ONB-41, PIPE-50)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('turns on with the escalation list, shows what it did and what it read', async () => {
    const fetchMock = fakeFetch([
      { method: 'PUT', path: '/onboarding/autopilot', body: { ...panel, rules: { ...panel.rules, enabled: true, escalateTo: ['ops@codewalnut.test'] } } },
      { path: '/onboarding/autopilot', body: panel },
      {
        path: '/autopilot/inbox',
        body: { canRead: true, items: [{ from: 'kiran@gmail.com', subject: 'Re: Coffee Chat', kind: 'CANDIDATE_REPLY', outcome: 'Extended to Mon 21 Dec and told them.', at: '2026-12-18T05:00:00Z' }] },
      },
    ])
    render(<OnboardingAutopilotPanel />)

    await userEvent.click(await screen.findByRole('button', { name: 'Set up' }))
    expect(screen.getByText('Reminded Priya: Laptop (due Fri 8 Jan)')).toBeInTheDocument()
    expect(await screen.findByText('Extended to Mon 21 Dec and told them.')).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Escalate to'), 'ops@codewalnut.test')
    await userEvent.click(screen.getByRole('button', { name: 'Turn on' }))

    const put = fetchMock.mock.calls.find(([, init]) => init?.method === 'PUT')!
    expect(JSON.parse(put[1]!.body as string)).toMatchObject({ enabled: true, escalateTo: ['ops@codewalnut.test'], notifyEmails: ['hr@codewalnut.test'] })
    expect(await screen.findByText(/checks every 30 minutes\./)).toBeInTheDocument()
  })
})
