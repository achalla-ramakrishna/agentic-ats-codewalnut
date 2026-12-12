import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { MyTask, OnboardingOptions, Packet, Template } from '../api/onboarding'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

const coordinator: Me = {
  id: 'hr-id',
  email: 'hr@codewalnut.test',
  name: 'Dev Onboarding Coordinator',
  roles: ['ONBOARDING_COORDINATOR'],
  capabilities: ['MANAGE_ONBOARDING', 'WORK_ONBOARDING_TASKS'],
  navigation: [
    { key: 'onboarding', label: 'Onboarding', path: '/onboarding' },
    { key: 'my-onboarding-tasks', label: 'My onboarding tasks', path: '/onboarding/my-tasks' },
    { key: 'onboarding-templates', label: 'Onboarding templates', path: '/onboarding/templates' },
  ],
}

const financeOwner: Me = {
  id: 'fin-id',
  email: 'finance@codewalnut.test',
  name: 'Dev Finance Owner',
  roles: ['ONBOARDING_TASK_OWNER'],
  capabilities: ['WORK_ONBOARDING_TASKS'],
  navigation: [{ key: 'my-onboarding-tasks', label: 'My onboarding tasks', path: '/onboarding/my-tasks' }],
}

const finance = { id: 'fin-id', name: 'Dev Finance Owner', email: 'finance@codewalnut.test' }
const it_ = { id: 'it-id', name: 'Dev IT Owner', email: 'it@codewalnut.test' }

const options: OnboardingOptions = {
  assignees: [finance, it_],
  categories: [
    { id: 'PAYROLL', label: 'Payroll' },
    { id: 'IT_EQUIPMENT', label: 'Laptop and equipment' },
  ],
  statuses: [
    { id: 'TODO', label: 'To do' },
    { id: 'IN_PROGRESS', label: 'In progress' },
    { id: 'DONE', label: 'Done' },
    { id: 'NOT_NEEDED', label: 'Not needed' },
  ],
}

const template: Template = {
  id: 'tpl1',
  name: 'CodeWalnut engineer (India)',
  description: null,
  active: true,
  tasks: [
    { id: 'tt1', position: 1, title: 'Payroll information', description: null, category: 'PAYROLL', categoryLabel: 'Payroll', defaultAssignee: finance, dueOffsetDays: -5, newHire: false, asks: [] },
    { id: 'tt2', position: 2, title: 'Laptop and accessories', description: null, category: 'IT_EQUIPMENT', categoryLabel: 'Laptop and equipment', defaultAssignee: null, dueOffsetDays: -1, newHire: false, asks: [] },
  ],
}

const packet: Packet = {
  summary: {
    id: 'p1',
    newHireName: 'Asha Rao',
    jobTitle: 'Java Developer',
    clientName: null,
    joiningDate: '2027-01-11',
    templateName: template.name,
    status: 'ACTIVE',
    statusLabel: 'In progress',
    done: 0,
    total: 2,
    unassigned: 0,
    overdue: 0,
    createdBy: { id: 'hr-id', name: 'Dev Onboarding Coordinator', email: 'hr@codewalnut.test' },
    createdAt: '2026-12-12T00:00:00Z',
  },
  newHireEmail: 'asha@example.com',
  applicationId: 'app1',
  tasks: [],
  newHireFirstSeenAt: null,
  newHireLastSeenAt: null,
}

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('Onboarding', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('starts a packet for an offered candidate with the template’s assignees, changing one (ONB-04, ONB-05)', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: coordinator },
      { path: '/onboarding/options', body: options },
      { path: '/onboarding/templates/tpl1', body: template },
      { path: '/onboarding/templates', body: [{ id: 'tpl1', name: template.name, description: null, active: true, taskCount: 2, updatedAt: '2026-12-12T00:00:00Z' }] },
      {
        path: '/onboarding/ready',
        body: [{ applicationId: 'app1', name: 'Asha Rao', email: 'asha@example.com', jobTitle: 'Java Developer', clientName: null, stage: 'OFFER_SENT', stageLabel: 'Offer sent', updatedAt: '2026-12-11T00:00:00Z' }],
      },
      { method: 'POST', path: '/onboarding/packets', status: 201, body: packet },
      { path: '/onboarding/packets/p1', body: packet },
      { path: '/onboarding/packets', body: [] },
    ])
    renderAt('/onboarding')

    await userEvent.click(await screen.findByRole('button', { name: 'Start onboarding' }))
    const form = await screen.findByRole('form', { name: 'New onboarding packet' })
    expect(within(form).getByLabelText('New hire')).toHaveValue('Asha Rao')
    // Inherited from the template: payroll goes to finance; the laptop is unassigned until someone is picked.
    expect(await within(form).findByLabelText('Assign Payroll information')).toHaveValue('fin-id')
    expect(within(form).getByLabelText('Assign Laptop and accessories')).toHaveValue('')
    await userEvent.selectOptions(within(form).getByLabelText('Assign Laptop and accessories'), 'it-id')
    await userEvent.type(within(form).getByLabelText('Joining date'), '2027-01-11')
    await userEvent.click(within(form).getByRole('button', { name: 'Start onboarding' }))

    const post = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!
    expect(JSON.parse(post[1]!.body as string)).toMatchObject({
      templateId: 'tpl1',
      applicationId: 'app1',
      newHireName: 'Asha Rao',
      joiningDate: '2027-01-11',
      assignments: [
        { templateTaskId: 'tt1', assigneeId: 'fin-id' },
        { templateTaskId: 'tt2', assigneeId: 'it-id' },
      ],
    })
    expect(await screen.findByRole('heading', { name: 'Asha Rao' })).toBeInTheDocument()
  })

  it('lets a task owner mark their task done (ONB-08)', async () => {
    const mine: MyTask = {
      task: {
        id: 't1',
        position: 1,
        title: 'Payroll information',
        description: 'Collect PAN and bank account',
        category: 'PAYROLL',
        categoryLabel: 'Payroll',
        assignee: finance,
        dueDate: '2027-01-06',
        overdue: false,
        status: 'TODO',
        statusLabel: 'To do',
        note: null,
        completedBy: null,
        completedAt: null,
        newHire: false,
        asks: [],
        answers: null,
      },
      packetId: 'p1',
      newHireName: 'Asha Rao',
      jobTitle: 'Java Developer',
      clientName: null,
      joiningDate: '2027-01-11',
      fromNewHire: [],
    }
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: financeOwner },
      { path: '/onboarding/my-tasks', body: [mine] },
      { method: 'PATCH', path: '/onboarding/packets/p1/tasks/t1', body: { ...mine.task, status: 'DONE' } },
    ])
    renderAt('/onboarding/my-tasks')

    expect(await screen.findByText('Payroll information')).toBeInTheDocument()
    expect(screen.getByText('Asha Rao')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Mark done' }))

    const patch = fetchMock.mock.calls.find(([, init]) => init?.method === 'PATCH')!
    expect(String(patch[0])).toBe('/api/v1/onboarding/packets/p1/tasks/t1')
    expect(JSON.parse(patch[1]!.body as string)).toEqual({ status: 'DONE' })
  })

  it('shows the invite that was not sent and sends it again (ONB-17)', async () => {
    const newHireTask = {
      id: 't9', position: 1, title: 'Your payroll details', description: null, category: 'PAYROLL' as const,
      categoryLabel: 'Payroll', assignee: null, dueDate: '2027-01-04', overdue: false, status: 'TODO' as const,
      statusLabel: 'To do', note: null, completedBy: null, completedAt: null, newHire: true, asks: [], answers: null,
    }
    const notSent: Packet = {
      ...packet,
      tasks: [newHireTask],
      invite: { status: 'NOT_SENT', sentAt: null, sentTo: null, sentBy: null,
        problem: "Your Google account isn't connected, so the invite couldn't go from your Gmail. Connect Google, then Send invite." },
    }
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: coordinator },
      { path: '/onboarding/options', body: options },
      { method: 'POST', path: '/onboarding/packets/p1/invite', body: { ...notSent, invite: { status: 'SENT', sentAt: '2026-12-12T10:00:00Z', sentTo: 'asha@example.com', sentBy: 'hr@codewalnut.test', problem: null } } },
      { path: '/onboarding/packets/p1', body: notSent },
    ])
    renderAt('/onboarding/packets/p1')

    const card = await screen.findByLabelText("New hire's portal")
    expect(within(card).getByText("The invite wasn't sent.")).toBeInTheDocument()
    expect(within(card).getByRole('link', { name: 'Connect Google' })).toBeInTheDocument()
    await userEvent.click(within(card).getByRole('button', { name: 'Send invite' }))

    expect(fetchMock.mock.calls.some(([url, init]) => String(url) === '/api/v1/onboarding/packets/p1/invite' && init?.method === 'POST')).toBe(true)
    expect(await within(card).findByText('asha@example.com')).toBeInTheDocument()
    expect(within(card).getByText(/Invite emailed to/)).toBeInTheDocument()
    expect(within(card).getByRole('button', { name: 'Send again' })).toBeInTheDocument()
  })
})
