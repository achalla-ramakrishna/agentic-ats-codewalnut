import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { AiInterviewsPage } from './AiInterviewsPage'

vi.mock('../auth/AuthContext', () => ({ useCan: () => true }))

const row = (id: string, name: string, jobId: string, jobTitle: string, format: 'RECORDED' | 'CALL' | 'TECH_CALL', extra: object) => ({
  jobId,
  jobTitle,
  format,
  candidate: {
    inviteId: id, applicationId: `a-${id}`, candidateName: name, stage: 'APPLIED', status: 'SUBMITTED', evaluation: 'DONE',
    usesAi: true, aiScore: null, markedPercent: null, areas: {}, summary: null, noticePeriod: null, expectedSalary: null,
    sentAt: new Date().toISOString(), submittedAt: new Date().toISOString(), videos: 3, verdicts: [], soundsRead: 0, maybeRead: 0,
    readingAlertedAt: null, ...extra,
  },
})

describe('AI interviews page (AINT-31)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('lists who took one across openings, with analytics and a link to the answers', async () => {
    fakeFetch([
      {
        path: '/ai-interviews/all',
        body: {
          interviews: [
            row('i1', 'Asha Rao', 'j1', 'Java Full Stack Developer', 'CALL', {
              aiScore: 82, areas: { TECHNICAL: 4, COMMUNICATION: 5 }, summary: 'Built a Spring Boot booking service.',
              noticePeriod: '30 days', verdicts: [{ reviewerName: 'Kaiser', decision: 'SELECT' }],
            }),
            row('i2', 'Ravi Kumar', 'j2', 'Front End Intern', 'RECORDED', { aiScore: 55, soundsRead: 2 }),
            row('i3', 'Meera N', 'j2', 'Front End Intern', 'RECORDED', { status: 'SENT', submittedAt: null, evaluation: null }),
          ],
        },
      },
    ])
    render(
      <MemoryRouter>
        <AiInterviewsPage />
      </MemoryRouter>,
    )
    const summary = await screen.findByRole('region', { name: 'Summary' })
    expect(summary).toHaveTextContent('3Sent')
    expect(summary).toHaveTextContent('2Taken · 67% of sent')
    expect(summary).toHaveTextContent('69Average AI score')
    expect(summary).toHaveTextContent('1Selected for next round')
    expect(summary).toHaveTextContent('1May have read answers out')
    expect(screen.getByRole('figure', { name: 'AI score' })).toHaveTextContent('80–1001 · 50%')
    expect(screen.getByText('By opening')).toBeInTheDocument()

    const asha = screen.getByRole('link', { name: 'Asha Rao' })
    expect(asha).toHaveAttribute('href', '/ai-reviews/i1')
    const ashaRow = asha.closest('tr') as HTMLElement
    expect(ashaRow).toHaveTextContent('☕ AI Coffee Chat')
    expect(ashaRow).toHaveTextContent('Built a Spring Boot booking service.')
    expect(ashaRow).toHaveTextContent('Notice: 30 days')
    expect(within(ashaRow).getByRole('link', { name: '▶ Answers & review' })).toBeInTheDocument()
    expect(screen.queryByText('Meera N')).not.toBeInTheDocument()

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Show' }), 'waiting')
    expect(screen.getByText('Meera N')).toBeInTheDocument()
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Type' }), 'CALL')
    expect(await screen.findByRole('region', { name: 'Summary' })).toHaveTextContent('1Sent')
  })

  it('picks the best Coffee Chats, sends them the AI Tech Interview and shortlists for Google Meet (AINT-33)', async () => {
    const fetchMock = fakeFetch([
      {
        path: '/ai-interviews/all',
        body: {
          interviews: [
            row('c1', 'Asha Rao', 'j1', 'Java Full Stack Developer', 'CALL', { aiScore: 82 }),
            row('c2', 'Ravi Kumar', 'j1', 'Java Full Stack Developer', 'CALL', { aiScore: 55 }),
            row('t1', 'Asha Rao', 'j1', 'Java Full Stack Developer', 'TECH_CALL', { applicationId: 'a-c1', aiScore: 78 }),
          ],
        },
      },
      { path: '/ai-interviews/tech-interviews', method: 'POST', body: { sent: ['t9'], skipped: [] } },
      { path: '/applications/a-c1/stage', method: 'PATCH', body: {} },
    ])
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    render(
      <MemoryRouter>
        <AiInterviewsPage />
      </MemoryRouter>,
    )
    const funnel = await screen.findByRole('region', { name: 'Funnel' })
    expect(funnel).toHaveTextContent('2☕ Took the Coffee Chat')
    expect(funnel).toHaveTextContent('1🧠 Took the Tech Interview')

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Type' }), 'CALL')
    await userEvent.click(screen.getByRole('button', { name: 'Tick' }))
    expect(screen.getByRole('checkbox', { name: 'Tick Asha Rao' })).toBeChecked()
    expect(screen.getByRole('checkbox', { name: 'Tick Ravi Kumar' })).not.toBeChecked()
    await userEvent.click(screen.getByRole('button', { name: '🧠 Send AI Tech Interview (1)' }))
    expect(await screen.findByText('Sent the AI Tech Interview to 1.')).toBeInTheDocument()
    const sent = fetchMock.mock.calls.find(([u, i]) => String(u).includes('/tech-interviews') && i?.method === 'POST')
    expect(JSON.parse(String(sent?.[1]?.body))).toEqual({ applicationIds: ['a-c1'], dueDays: 3, sendEmail: true })

    await userEvent.click(screen.getByRole('checkbox', { name: 'Tick Asha Rao' }))
    await userEvent.click(screen.getByRole('button', { name: '✅ Shortlist for Google Meet (1)' }))
    expect(await screen.findByText('Shortlisted 1 for the Google Meet interview.')).toBeInTheDocument()
  })
})
