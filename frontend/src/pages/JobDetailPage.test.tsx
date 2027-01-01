import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { ApplicationRow } from '../api/tracker'
import type { Me } from '../api/types'
import { App } from '../App'
import { matchesInsight, matchesSearch } from './JobDetailPage'
import type { InsightSummary } from '../api/insights'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

const recruiter: Me = {
  id: 'r1',
  email: 'recruiter@codewalnut.test',
  name: 'Dev Recruiter',
  roles: ['RECRUITER'],
  capabilities: ['VIEW_JOBS', 'MANAGE_JOBS', 'VIEW_CANDIDATES', 'MESSAGE_CANDIDATES'],
  navigation: [{ key: 'jobs', label: 'Openings', path: '/jobs' }],
}

const stages = [
  { key: 'SOURCED', label: 'Applied / Sourced', exit: false },
  { key: 'INTERVIEWED', label: 'Interviewed', exit: false },
  { key: 'SUBMITTED_TO_CLIENT', label: 'Submitted to client', exit: false },
  { key: 'REJECTED', label: 'Rejected', exit: true },
]

const job = {
  id: 'j1',
  title: 'Acme – Interns',
  client: { id: 'c1', name: 'Acme', notes: null },
  hiringType: 'CLIENT_DEPLOYED',
  hiringTypeLabel: 'Client – CodeWalnut payroll',
  openings: 10,
  status: 'OPEN',
  description: null,
  createdAt: '2026-09-28T00:00:00Z',
  stageCounts: { INTERVIEWED: 1 },
  total: 1,
}

const row = {
  id: 'a1',
  jobId: 'j1',
  jobTitle: 'Acme – Interns',
  clientName: 'Acme',
  candidateId: 'p1',
  name: 'Asha Rao',
  email: 'asha@example.com',
  phone: '9000000001',
  stage: 'INTERVIEWED',
  stageLabel: 'Interviewed',
  updatedAt: '2026-09-28T00:00:00Z',
  lastNote: null,
  documents: ['ORIGINAL_RESUME'],
}

const noInsights = {
  available: false,
  hasDescription: false,
  analyzed: 0,
  pending: 0,
  failed: 0,
  noResume: 0,
  notAnalyzed: 1,
  insights: [],
  contactNext: [],
  closestToSelection: [],
}

const insight: InsightSummary = {
  applicationId: 'a1',
  status: 'DONE',
  fitPercent: 50,
  headline: null,
  error: null,
  stale: false,
  met: 1,
  partial: 0,
  total: 2,
  skills: [],
  projects: 0,
  experienceMonths: 0,
  graduationYear: null,
}

function renderJob(at = '/jobs/j1') {
  return render(
    <MemoryRouter initialEntries={[at]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('JobDetailPage', () => {
  beforeEach(() => {
    window.sessionStorage.clear()
    window.localStorage.clear()
  })
  afterEach(() => vi.unstubAllGlobals())

  it('shows the pipeline with stage counts and résumé markers', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [row] },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: job },
    ])
    renderJob()

    expect(await screen.findByRole('heading', { name: 'Acme – Interns' })).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: 'Asha Rao' })).toBeInTheDocument()
    expect(screen.getByTitle('Original résumé')).toHaveClass('has')
    expect(screen.getByTitle('CodeWalnut résumé')).not.toHaveClass('has')
    // INT-56: the same steps as on Hiring steps, not the stages.
    expect(await screen.findByRole('button', { name: 'Step 4 - In person interview 1' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Step 1 - 15 min call 0' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Interviewed/ })).not.toBeInTheDocument()
    expect(screen.getByRole('cell', { name: 'Step 4 - In person interview' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Step 5 - HR round 0' }))
    expect(screen.getByText(/No candidates match in Step 5 - HR round/)).toBeInTheDocument()
  })

  it('pages the list by best match, selects a page and emails it, then hides those already emailed (PIPE-19)', async () => {
    const portal = (match: number) => ({
      source: 'Naukri', experience: '5 Year(s)', experienceYears: 5, currentRole: 'Engineer at Example', skills: ['Java'],
      headline: 'Java developer', noticePeriod: '15 Days or less', location: 'Bengaluru', matchPercent: match, summary: null,
    })
    // 32 people with matches 1..32 %; one has no email; one was already emailed.
    const people = Array.from({ length: 32 }, (_, i) => ({
      ...row,
      id: `a${i + 1}`,
      name: `Person ${String(i + 1).padStart(2, '0')}`,
      email: i === 30 ? null : `p${i + 1}@example.com`,
      portal: portal(i + 1),
      lastEmailedAt: i === 31 ? '2026-10-10T10:00:00Z' : null,
    }))
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: people },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: { ...job, total: 32 } },
      { path: '/google/status', body: { available: true, calendarConnected: true, mailConnected: true, redirectUri: 'x' } },
      ...people.map((p) => ({ path: `/applications/${p.id}/messages`, method: 'POST', status: 201, body: {} })),
    ])
    renderJob()

    // Ranked best match first, 30 per page: Person 32 (emailed) leads, Person 03 ends page 1.
    expect(await screen.findByText(/Showing 1–30 of 32, best match first/)).toBeInTheDocument()
    expect(screen.getByText(/Emailed (10 Oct|Oct 10)/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Person 03' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Person 02' })).not.toBeInTheDocument()

    // Hide the one already emailed: page 1 is now Person 31 (no email) down to Person 02.
    await userEvent.click(screen.getByLabelText('Hide people already emailed'))
    expect(screen.queryByRole('link', { name: 'Person 32' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Select this page (29)' }))
    expect(screen.getByRole('checkbox', { name: 'Select Person 02' })).toBeChecked()
    expect(screen.getByRole('checkbox', { name: 'Select Person 31' })).not.toBeChecked()

    await userEvent.click(screen.getByRole('button', { name: 'Next ›' }))
    expect(screen.getByRole('link', { name: 'Person 01' })).toBeInTheDocument()
    expect(screen.getByText(/Page 2 of 2/)).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Email selected (29)' }))
    expect(screen.getByLabelText('Template')).toHaveValue('resume_request')
    await userEvent.click(await screen.findByRole('button', { name: 'Send email to 29' }))
    expect(await screen.findByText(/Emailed 29 candidates/)).toBeInTheDocument()
    const sent = fetchMock.mock.calls.filter(([url, init]) => String(url).includes('/messages') && init?.method === 'POST')
    expect(sent).toHaveLength(29)
    // Best match first.
    expect(String(sent[0][0])).toBe('/api/v1/applications/a30/messages')
    expect(JSON.parse(sent[0][1]!.body as string).body).toContain('Hi Person,')
  })

  it('filters to people who sent a résumé and WhatsApps them one click each (PIPE-20)', async () => {
    const people = [
      { ...row, id: 'a1', name: 'Asha Rao', documents: ['ORIGINAL_RESUME'], portal: null },
      { ...row, id: 'a2', name: 'Bala Test', documents: [], portal: null },
    ]
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: people },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: { ...job, total: 2 } },
      { path: '/whatsapp/status', body: { apiEnabled: false, repliesEnabled: false } },
      { path: '/applications/a1/messages', method: 'POST', status: 201, body: { id: 'm1', whatsappLink: 'https://wa.me/919000000001?text=hi' } },
    ])
    const tab = { location: { href: '' }, close: vi.fn() }
    vi.stubGlobal('open', vi.fn(() => tab))
    renderJob()

    await userEvent.click(await screen.findByRole('button', { name: /Résumé uploaded 1/ }))
    expect(screen.queryByRole('button', { name: 'Bala Test' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Select this page (1)' }))
    await userEvent.click(screen.getByRole('button', { name: 'WhatsApp selected (1)' }))

    const open = screen.getByRole('button', { name: 'WhatsApp Asha Rao' })
    expect(open).toBeDisabled() // the [day, time] slots must be filled in first
    const box = screen.getByLabelText('Message')
    await userEvent.clear(box)
    await userEvent.click(box)
    await userEvent.paste('Hi {firstName}, are you free on Thursday at 11?')
    await userEvent.click(open)

    expect(await screen.findByText('Opened')).toBeInTheDocument()
    expect(tab.location.href).toBe('https://wa.me/919000000001?text=hi')
    const call = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/applications/a1/messages'))!
    expect(JSON.parse(call[1]!.body as string)).toMatchObject({ body: 'Hi Asha, are you free on Thursday at 11?', sendEmail: false, sendWhatsApp: true })
    await userEvent.click(screen.getByRole('button', { name: 'Done' }))
    expect(screen.queryByRole('region', { name: 'Selected candidates' })).not.toBeInTheDocument() // PIPE-77
  })

  it('says when someone ticked is not on the page, and unticks them in one press (PIPE-77)', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [{ ...row, id: 'a1', name: 'Asha Rao' }, { ...row, id: 'a2', name: 'Bala Test' }] },
      { path: '/jobs/j1/hiring-steps', body: {} },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: { ...job, total: 2 } },
    ])
    renderJob()
    await userEvent.click(await screen.findByRole('checkbox', { name: 'Select Asha Rao' }))
    const bar = screen.getByRole('region', { name: 'Selected candidates' })
    expect(bar).not.toHaveTextContent('on this page')
    await userEvent.type(screen.getByRole('searchbox'), 'bala')
    expect(bar).toHaveTextContent('1 selectednone on this page')
    await userEvent.click(screen.getByRole('checkbox', { name: 'Select Bala Test' }))
    expect(bar).toHaveTextContent('2 selected1 of them not on this page')
    await userEvent.click(within(bar).getByRole('button', { name: 'Untick that one' }))
    expect(bar).toHaveTextContent('1 selected')
    expect(bar).not.toHaveTextContent('on this page')
    await userEvent.clear(screen.getByRole('searchbox'))
    expect(screen.getByRole('checkbox', { name: 'Select Asha Rao' })).not.toBeChecked()
    expect(screen.getByRole('checkbox', { name: 'Select Bala Test' })).toBeChecked()
  })

  it('previews a pasted table before importing', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [] },
      {
        method: 'POST',
        path: '/jobs/j1/applications/import',
        body: {
          dryRun: true,
          added: 1,
          skipped: 1,
          rows: [
            { line: 2, name: 'Asha Rao', email: 'asha@example.com', phone: '9000000001', outcome: 'NEW', issues: [] },
            { line: 3, name: 'Kavya', email: null, phone: null, outcome: 'ALREADY_IN_OPENING', issues: ['No phone'] },
          ],
        },
      },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: { ...job, stageCounts: {}, total: 0 } },
    ])
    renderJob()

    await userEvent.click(await screen.findByText('+ Add candidates ▾'))
    await userEvent.click(screen.getByRole('menuitem', { name: 'Import from spreadsheet' }))
    await userEvent.type(screen.getByLabelText('Pasted rows'), 'name\temail\nAsha Rao\tasha@example.com')
    await userEvent.click(screen.getByRole('button', { name: 'Preview' }))

    const table = await screen.findByRole('table')
    expect(within(table).getByText('Will be added')).toBeInTheDocument()
    expect(within(table).getByText('No phone')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Import 1' })).toBeEnabled()

    const call = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/import'))!
    expect(JSON.parse(call[1]!.body as string)).toMatchObject({ stage: 'SOURCED', dryRun: true })
  })

  it('offers to email the candidate after a stage change, with the matching template', async () => {
    vi.stubGlobal('prompt', vi.fn(() => 'Not the right fit for this role'))
    const tab = { location: { href: '' }, close: vi.fn() }
    vi.stubGlobal('open', vi.fn(() => tab))
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [row] },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: job },
      { method: 'PATCH', path: '/applications/a1/stage', body: { ...row, stage: 'REJECTED', stageLabel: 'Rejected' } },
      { path: '/applications/a1/history', body: [] },
      { path: '/candidates/p1/documents', body: [] },
      { path: '/applications/a1/messages', body: [] },
      { path: '/google/status', body: { available: true, calendarConnected: true, mailConnected: true, redirectUri: 'x' } },
      {
        method: 'POST',
        path: '/applications/a1/messages',
        status: 201,
        body: { id: 'm1', channel: 'CANDIDATE', authorType: 'STAFF', authorEmail: recruiter.email, authorName: 'Dev Recruiter', subject: 's', body: 'b', emailed: true, createdAt: '2026-09-29T00:00:00Z' },
      },
      { path: '/applications/a1/journey', status: 404 },
      { path: '/applications/a1', body: { ...row, stage: 'REJECTED', stageLabel: 'Rejected' } },
    ])
    renderJob()

    await userEvent.click(await screen.findByLabelText('Change stage')) // a column of its own, off until someone wants it
    await userEvent.selectOptions(await screen.findByLabelText('Stage for Asha Rao'), 'REJECTED')
    expect(await screen.findByText(/Let them know\?/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Email Asha' }))

    expect(await screen.findByRole('tab', { name: 'Messages' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByLabelText('Email subject')).toHaveValue('Your application for Acme – Interns at CodeWalnut')
    const message = screen.getByLabelText('Message') as HTMLTextAreaElement
    expect(message.value).toContain('Hi Asha,')
    expect(message.value).toContain('not to move forward')
    expect(message.value).toContain('Dev Recruiter')

    await userEvent.click(await screen.findByRole('button', { name: 'Send email & WhatsApp' }))
    expect(await screen.findByText('Emailed to asha@example.com from your Gmail.')).toBeInTheDocument()
    expect(tab.close).toHaveBeenCalled()
    const post = fetchMock.mock.calls.find(([url, init]) => String(url).endsWith('/messages') && init?.method === 'POST')!
    expect(JSON.parse(post[1]!.body as string)).toMatchObject({ channel: 'CANDIDATE', sendEmail: true, sendWhatsApp: true })
  })

  it('finds a candidate by name, email or phone without scrolling', async () => {
    const more = [
      row,
      { ...row, id: 'a2', candidateId: 'p2', name: 'Kiran Kumar', email: 'kiran@example.com', phone: '9876543210', stage: 'REJECTED', stageLabel: 'Rejected' },
      { ...row, id: 'a3', candidateId: 'p3', name: 'Meera Iyer', email: 'meera@example.com', phone: '9123456780' },
    ]
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: more },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: { ...job, total: 3 } },
      { path: '/applications/a3/history', body: [] },
      { path: '/candidates/p3/profile', body: { id: 'p3', name: 'Meera Iyer', email: 'meera@example.com', phone: '9123456780' } },
      { path: '/candidates/p3/documents', body: [] },
      { path: '/candidates/p3/document-requests', body: [] },
      { path: '/applications/a3/client-share', body: { applicationId: 'a3', clientName: 'Acme', active: false, documentIds: [] } },
      { path: '/applications/a3/interviews', body: [] },
      { path: '/applications/a3/journey', status: 404 },
      { path: '/applications/a3', body: more[2] },
    ])
    renderJob()

    const search = await screen.findByLabelText('Search candidates in this opening')
    await screen.findByRole('link', { name: 'Kiran Kumar' })
    await userEvent.type(search, 'kumar')
    expect(screen.getByRole('link', { name: 'Kiran Kumar' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Asha Rao' })).not.toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Showing 1 of 3')

    await userEvent.clear(search)
    await userEvent.type(search, '91234')
    expect(screen.getByRole('link', { name: 'Meera Iyer' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Kiran Kumar' })).not.toBeInTheDocument()
    await userEvent.type(search, '{Enter}')
    expect(await screen.findByRole('heading', { name: 'Meera Iyer' })).toBeInTheDocument()
    // Back to the opening: the search is as it was left (PIPE-54).
    await userEvent.click(screen.getByRole('link', { name: '← Acme – Interns' }))
    expect(await screen.findByLabelText('Search candidates in this opening')).toHaveValue('91234')
  })

  it('exports the people on screen as phone contacts (.vcf) or a spreadsheet', async () => {
    const other = { ...row, id: 'a2', candidateId: 'p2', name: 'Ravi Kumar', email: 'ravi@example.com', phone: '9000000002' }
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [row, other] },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1/contacts/export', method: 'POST', body: {} },
      { path: '/jobs/j1', body: job },
    ])
    vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: vi.fn(() => 'blob:x'), revokeObjectURL: vi.fn() }))
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
    renderJob()

    await userEvent.type(await screen.findByLabelText('Search candidates in this opening'), 'Ravi')
    await userEvent.click(screen.getByText('⬇ Export contacts ▾'))
    const menu = screen.getByRole('menu', { name: 'Export contacts' })
    expect(menu).toHaveTextContent('1 person (matching your filters)')
    await userEvent.click(within(menu).getByRole('menuitem', { name: /For iPhone/ }))
    await vi.waitFor(() => expect(click).toHaveBeenCalled())
    const call = fetchMock.mock.calls.find(([url]) => String(url).includes('/contacts/export'))!
    expect(JSON.parse(call[1]!.body as string)).toEqual({ format: 'VCF', applicationIds: ['a2'] })
    click.mockRestore()
  })

  it('says why there are no match scores and leads to the job description (AI-32)', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [row] },
      {
        path: '/jobs/j1/insights',
        body: { ...noInsights, available: true, analyzed: 1, notAnalyzed: 0, insights: [{ ...insight, fitPercent: null, total: 0 }] },
      },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: job },
    ])
    renderJob()
    const note = await screen.findByRole('note', { name: 'Match scores' })
    expect(note).toHaveTextContent('No job description yet')
    await userEvent.click(within(note).getByRole('button', { name: 'Add the job description' }))
    expect(await screen.findByRole('tab', { name: 'Settings', selected: true })).toBeInTheDocument()
  })

  it('combines search with the stage filter and offers to clear', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [row] },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: job },
    ])
    renderJob()

    await userEvent.type(await screen.findByLabelText('Search candidates in this opening'), 'nobody')
    expect(screen.getByText(/No candidates match “nobody”/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Clear search' }))
    expect(screen.getByRole('link', { name: 'Asha Rao' })).toBeInTheDocument()
  })

  it('turns a typed instruction into AI suggestions to review', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [row] },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: job },
      { path: '/assistant/status', body: { available: true } },
      {
        method: 'POST',
        path: '/jobs/j1/assistant',
        body: {
          instruction: 'asha is shortlisted',
          summary: 'Move 1 candidate to Shortlisted.',
          aiGenerated: true,
          actions: [{ type: 'MOVE_STAGE', applicationId: 'a1', candidateName: 'Asha Rao', fromStage: 'INTERVIEWED', fromLabel: 'Interviewed', toStage: 'SHORTLISTED', toLabel: 'Shortlisted', note: null, needsReason: false }],
          unresolved: [],
          notes: [],
        },
      },
    ])
    renderJob()

    const search = await screen.findByLabelText('Search candidates in this opening')
    await userEvent.type(search, 'asha is shortlisted')
    await userEvent.click(await screen.findByRole('button', { name: '🧭 Ask Scout' }))

    const card = await screen.findByRole('region', { name: 'AI assistant suggestion' })
    expect(within(card).getByText(/Interviewed →/)).toBeInTheDocument()
    expect(search).toHaveValue('')
    const ask = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/jobs/j1/assistant'))!
    expect(JSON.parse(ask[1]!.body as string)).toEqual({ instruction: 'asha is shortlisted' })
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === 'PATCH')).toBe(false)
  })

  it('shows AI match scores, résumé filters, sorting and suggestions', async () => {
    const ravi = { ...row, id: 'a2', candidateId: 'p2', name: 'Ravi Teja', email: 'ravi@example.com', phone: '9000000002', stage: 'SOURCED', stageLabel: 'Applied / Sourced' }
    const asha = { ...row, stage: 'SOURCED', stageLabel: 'Applied / Sourced' }
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [asha, ravi] },
      {
        path: '/jobs/j1/insights',
        body: {
          ...noInsights,
          available: true,
          hasDescription: true,
          analyzed: 2,
          notAnalyzed: 0,
          insights: [
            { ...insight, applicationId: 'a1', fitPercent: 40, projects: 0, skills: ['Python'] },
            { ...insight, applicationId: 'a2', fitPercent: 90, projects: 2, skills: ['Java', 'Spring Boot'] },
          ],
          contactNext: [{ applicationId: 'a2', candidateName: 'Ravi Teja', stageLabel: 'Applied / Sourced', fitPercent: 90, reason: 'Meets 3 of 3 requirements' }],
        },
      },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: { ...job, total: 2 } },
    ])
    renderJob()

    const panel = await screen.findByRole('region', { name: 'AI suggestions' })
    expect(within(panel).getByText('Meets 3 of 3 requirements')).toBeInTheDocument()
    expect(await screen.findByText('90%')).toBeInTheDocument()
    expect(screen.getByRole('menuitem', { name: 'Upload résumés', hidden: true })).toBeInTheDocument()

    await userEvent.selectOptions(screen.getByLabelText('Sort candidates'), 'match')
    const names = () => screen.getAllByRole('row').slice(1).map((r) => within(r).getAllByRole('link')[0].textContent)
    expect(names()).toEqual(['Ravi Teja', 'Asha Rao'])

    await userEvent.click(screen.getByRole('button', { name: /Has projects/ }))
    expect(names()).toEqual(['Ravi Teja'])
    await userEvent.click(screen.getByRole('button', { name: /Has projects/ }))
    await userEvent.selectOptions(screen.getByLabelText('Filter by skill'), 'Python')
    expect(names()).toEqual(['Asha Rao'])
  })

  it('answers a question with the candidates it points to', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [row] },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/jobs/j1', body: job },
      { path: '/assistant/status', body: { available: true } },
      { path: '/applications/a1/journey', status: 404 },
      { path: '/applications/a1/interviews', body: [] },
      { path: '/applications/a1', body: row },
      {
        method: 'POST',
        path: '/jobs/j1/assistant',
        body: {
          instruction: 'who has worked on spring boot projects?',
          summary: 'Answered.',
          aiGenerated: true,
          actions: [],
          unresolved: [],
          notes: [],
          answer: 'Asha built two Spring Boot projects.',
          matches: [{ applicationId: 'a1', name: 'Asha Rao', stageLabel: 'Interviewed', fitPercent: 80, reason: 'Two Spring Boot projects' }],
        },
      },
    ])
    renderJob()

    await userEvent.type(await screen.findByLabelText('Search candidates in this opening'), 'who has worked on spring boot projects?')
    await userEvent.click(await screen.findByRole('button', { name: '🧭 Ask Scout' }))

    const card = await screen.findByRole('region', { name: 'AI assistant suggestion' })
    expect(within(card).getByText('Answered by AI')).toBeInTheDocument()
    expect(within(card).getByText('Asha built two Spring Boot projects.')).toBeInTheDocument()
    expect(within(card).getByText(/80% match · Two Spring Boot projects/)).toBeInTheDocument()
    expect(within(card).queryByRole('button', { name: /Apply/ })).not.toBeInTheDocument()
    await userEvent.click(within(card).getByRole('button', { name: 'Asha Rao' }))
    expect(await screen.findByRole('heading', { name: 'Asha Rao' })).toBeInTheDocument()
  })
})

describe('matchesInsight', () => {
  it('needs a read résumé and every chosen filter to match', () => {
    const i = { ...insight, fitPercent: 80, projects: 1, experienceMonths: 0, skills: ['React'], graduationYear: 2026 }
    expect(matchesInsight(undefined, [], '', '')).toBe(true)
    expect(matchesInsight(undefined, ['strong'], '', '')).toBe(false)
    expect(matchesInsight(i, ['strong', 'projects', 'fresher'], 'react', '2026')).toBe(true)
    expect(matchesInsight(i, ['experience'], '', '')).toBe(false)
    expect(matchesInsight(i, [], 'Java', '')).toBe(false)
    expect(matchesInsight({ ...i, status: 'PENDING' }, ['strong'], '', '')).toBe(false)
  })
})

describe('matchesSearch', () => {
  const r = { ...row, name: 'Asha Rao', email: 'asha.rao@example.com', phone: '+919000000001' } as unknown as ApplicationRow
  it('matches any part of the name or email, every word must match', () => {
    expect(matchesSearch(r, 'asha')).toBe(true)
    expect(matchesSearch(r, 'RAO asha')).toBe(true)
    expect(matchesSearch(r, 'example.com')).toBe(true)
    expect(matchesSearch(r, 'asha kumar')).toBe(false)
  })
  it('matches phone digits with or without +91 and spacing', () => {
    expect(matchesSearch(r, '9000000001')).toBe(true)
    expect(matchesSearch(r, '+91 9000000001')).toBe(true)
    expect(matchesSearch(r, '919000000001')).toBe(true)
    expect(matchesSearch(r, '0001')).toBe(true)
    expect(matchesSearch(r, '12')).toBe(false)
  })
  it('an empty search matches everyone', () => {
    expect(matchesSearch(r, '   ')).toBe(true)
  })

  describe('simpler opening page (AINT-15)', () => {
    const base = [
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: recruiter },
      { path: '/stages', body: stages },
      { path: '/jobs/j1/applications', body: [row] },
      { path: '/jobs/j1/hiring-steps', body: { a1: 'IN_PERSON' } },
      { path: '/jobs/j1/insights', body: noInsights },
      { path: '/jobs/j1/tests', body: [] },
      { path: '/google/status', body: { available: true, calendarConnected: false, mailConnected: false, redirectUri: '' } },
      {
        path: '/assessments',
        body: [{ id: 't1', title: 'AI interview — Acme – Interns — Set A', category: 'INTERVIEW', status: 'READY', jobId: 'j1', questionCount: 46,
          durationMinutes: 120, passPercent: 0, description: null, totalPoints: 26, invites: 0, updatedAt: '2026-11-13T00:00:00Z', taken: 0 }],
      },
      { path: '/applications/a1/tests', method: 'POST', status: 201, body: { invite: { id: 'n1' }, message: {} } },
      { path: '/jobs/j1/ai-interviews', body: { candidates: [], sent: 0, started: 0, submitted: 0, reviewed: 0 } },
      { path: '/jobs/j1', body: job },
    ]
    afterEach(() => window.sessionStorage.clear())

    it('has tabs, and sends the AI interview to the selected people with their links to copy', async () => {
      const fetchMock = fakeFetch(base)
      renderJob()
      expect(await screen.findByRole('tab', { name: 'Candidates (1)' })).toHaveAttribute('aria-selected', 'true')
      expect(screen.getByRole('button', { name: 'Connect Gmail' })).toBeInTheDocument()

      await userEvent.click(await screen.findByRole('checkbox', { name: 'Select Asha Rao' }))
      const bar = screen.getByRole('region', { name: 'Selected candidates' })
      await userEvent.click(within(bar).getByRole('button', { name: '🎥 Send AI interview (1)' }))
      const dialog = await screen.findByRole('dialog', { name: 'Send the AI interview to 1 candidate' })
      expect(within(dialog).getByLabelText('Interview')).toHaveValue('t1')
      // Gmail isn't connected, so the email box starts unticked and the links are listed instead.
      expect(within(dialog).getByLabelText('Email them the link from my Gmail')).not.toBeChecked()
      await userEvent.click(within(dialog).getByRole('button', { name: 'Send AI interview to 1' }))
      expect(await within(dialog).findByText(/Sent to 1/)).toBeInTheDocument()
      expect((within(dialog).getByLabelText('Interview links') as HTMLTextAreaElement).value).toContain('Asha Rao: http')
      const sent = fetchMock.mock.calls.find(([url, init]) => String(url).endsWith('/applications/a1/tests') && init?.method === 'POST')!
      expect(JSON.parse(sent[1]!.body as string)).toMatchObject({ assessmentId: 't1', dueDays: 3, sendEmail: false })

      await userEvent.click(within(dialog).getByRole('button', { name: 'Close' }))
      // PIPE-77: whoever it went to is no longer ticked, so the next one can't go to them too.
      expect(screen.getByRole('checkbox', { name: 'Select Asha Rao' })).not.toBeChecked()
      expect(screen.queryByRole('region', { name: 'Selected candidates' })).not.toBeInTheDocument()
      // PIPE-57: three tabs; the rest are sections that load when opened.
      expect(screen.getAllByRole('tab').map((x) => x.textContent)).toEqual(['Candidates (1)', 'Progress', 'Settings'])
      await userEvent.click(screen.getByRole('tab', { name: 'Settings' }))
      expect(screen.queryByLabelText('Question set')).not.toBeInTheDocument()
      await userEvent.click(screen.getByRole('button', { name: /AI interview and AI Coffee Chat/ }))
      expect(await screen.findByLabelText('Question set')).toBeInTheDocument()
      expect(screen.queryByRole('checkbox', { name: 'Select Asha Rao' })).not.toBeInTheDocument()
    })

    it('chooses the opening’s code reviewer under Settings (ASMT-54), and older links open the right section (PIPE-57)', async () => {
      const fetchMock = fakeFetch([
        { path: '/take-homes/reviewers', body: [{ name: 'Priya Sample', email: 'priya@codewalnut.test' }] },
        { path: '/jobs/j1/slots', body: { slots: [], free: 0, booked: 0, scheduled: 0 } },
        { path: '/jobs/j1', method: 'PATCH', body: { ...job, codeReviewerEmail: 'priya@codewalnut.test' } },
        ...base,
      ])
      renderJob('/jobs/j1?tab=slots')
      expect(await screen.findByRole('tab', { name: 'Settings' })).toHaveAttribute('aria-selected', 'true')
      expect(screen.getByRole('button', { name: /Interview slots/ })).toHaveAttribute('aria-expanded', 'true')
      await userEvent.click(screen.getByRole('button', { name: /^Code reviewer/ }))
      await screen.findByRole('option', { name: 'Priya Sample' })
      await userEvent.selectOptions(screen.getByLabelText('Code reviewer'), 'priya@codewalnut.test')
      expect(await screen.findByText('Saved.')).toBeInTheDocument()
      const saved = fetchMock.mock.calls.find(([, init]) => init?.method === 'PATCH')!
      expect(JSON.parse(saved[1]!.body as string)).toEqual({ codeReviewerEmail: 'priya@codewalnut.test' })
    })

    it('sends the AI interview to an email address typed in, adding them to the opening (AINT-16)', async () => {
      const fetchMock = fakeFetch([
        { path: '/jobs/j1/applications', method: 'POST', status: 201,
          body: { ...row, id: 'a9', name: 'Nisha Patel', email: 'nisha.patel@example.com', stage: 'SOURCED' } },
        { path: '/applications/a9/tests', method: 'POST', status: 201, body: { invite: { id: 'n9' }, message: {} } },
        ...base,
      ])
      renderJob()
      await userEvent.click(await screen.findByRole('button', { name: '🎥 Send AI interview by email address' }))
      const dialog = await screen.findByRole('dialog', { name: 'Send the AI interview' })
      await userEvent.type(within(dialog).getByLabelText(/Also send to/), 'nisha.patel@example.com')
      expect(within(dialog).getByText(/Adding: Nisha Patel \(nisha.patel@example.com\)/)).toBeInTheDocument()
      await userEvent.click(within(dialog).getByRole('button', { name: 'Send AI interview to 1' }))
      expect(await within(dialog).findByText(/Sent to 1/)).toBeInTheDocument()
      const added = fetchMock.mock.calls.find(([url, init]) => String(url).endsWith('/jobs/j1/applications') && init?.method === 'POST')!
      expect(JSON.parse(added[1]!.body as string)).toMatchObject({ name: 'Nisha Patel', email: 'nisha.patel@example.com', stage: 'SOURCED' })
      expect(fetchMock.mock.calls.some(([url, init]) => String(url).endsWith('/applications/a9/tests') && init?.method === 'POST')).toBe(true)
    })

    it('keeps the selection while connecting Gmail', async () => {
      fakeFetch(base)
      const assign = vi.fn()
      vi.stubGlobal('location', { ...window.location, assign, origin: 'http://localhost' })
      const first = renderJob()
      await userEvent.click(await screen.findByRole('checkbox', { name: 'Select Asha Rao' }))
      await userEvent.click(screen.getByRole('button', { name: 'Connect Gmail' }))
      expect(assign).toHaveBeenCalledWith(expect.stringContaining('/api/v1/google/connect?returnTo='))
      first.unmount()

      renderJob() // back from Google
      const box = await screen.findByRole('checkbox', { name: 'Select Asha Rao' })
      await vi.waitFor(() => expect(box).toBeChecked())
      expect(screen.getByRole('region', { name: 'Selected candidates' })).toHaveTextContent('1 selected')
    })
  })
})
