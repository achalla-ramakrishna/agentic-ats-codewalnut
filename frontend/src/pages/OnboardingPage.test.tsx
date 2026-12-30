import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ApprovalInbox, MyTask, OnboardingOptions, Packet, Readiness, Task, TaskWork, Template } from '../api/onboarding'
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

const work = (patch: Partial<TaskWork> = {}): TaskWork => ({
  typeId: 'type-fin',
  typeName: 'Finance',
  doneMeans: null,
  approvalOverride: null,
  approverOverrideId: null,
  files: [],
  approval: {
    level: 'HUMAN', levelLabel: 'A person approves', approver: null, backupApprover: null, adminsApprove: true,
    submittedAt: null, verdict: null, checkedByAi: false, checks: [], approvedBy: null, approvedByAi: false,
    approvedAt: null, undoUntil: null, sentBackReason: null, sentBackAt: null, canApprove: false, canUndo: false,
  },
  ...patch,
})

const readiness: Readiness = {
  total: 2, done: 0, notNeeded: 0, waiting: 0, open: 2, approvedByAi: 0, approvedByPeople: 0, sentBack: 0,
  ready: false, summary: ['0 of 2 tasks done', '2 still to do'], signedOffAt: null, signedOffBy: null, canSignOff: false,
}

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
  types: [
    { id: 'type-fin', name: 'Finance', kind: 'PAYROLL', kindLabel: 'Payroll', approvalLevel: 'HUMAN', approvalLabel: 'A person approves', approver: null, backupApprover: null, active: true, position: 1 },
    { id: 'type-infra', name: 'Infra', kind: 'IT_EQUIPMENT', kindLabel: 'Laptop and equipment', approvalLevel: 'AI_CHECKED', approvalLabel: 'AI-checked', approver: null, backupApprover: null, active: true, position: 2 },
  ],
  approvalLevels: [
    { id: 'NONE', label: 'No approval' },
    { id: 'AI_CHECKED', label: 'AI-checked' },
    { id: 'HUMAN', label: 'A person approves' },
  ],
}

const template: Template = {
  id: 'tpl1',
  name: 'CodeWalnut engineer (India)',
  description: null,
  active: true,
  tasks: [
    { id: 'tt1', position: 1, title: 'Payroll information', description: null, category: 'PAYROLL', categoryLabel: 'Payroll', defaultAssignee: finance, dueOffsetDays: -5, newHire: false, asks: [], typeId: 'type-fin', doneMeans: null, approvalLevel: null, approver: null, files: [] },
    { id: 'tt2', position: 2, title: 'Laptop and accessories', description: null, category: 'IT_EQUIPMENT', categoryLabel: 'Laptop and equipment', defaultAssignee: null, dueOffsetDays: -1, newHire: false, asks: [], typeId: 'type-infra', doneMeans: null, approvalLevel: null, approver: null, files: [] },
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
    name: 'Asha Rao · Java Developer',
  },
  newHireEmail: 'asha@example.com',
  applicationId: 'app1',
  tasks: [],
  newHireFirstSeenAt: null,
  newHireLastSeenAt: null,
  readiness,
}

const laptopTask: Task = {
  id: 't1', position: 1, title: 'Laptop and accessories', description: null, category: 'IT_EQUIPMENT',
  categoryLabel: 'Laptop and equipment', assignee: null, dueDate: '2027-01-08', overdue: false, status: 'TODO',
  statusLabel: 'To do', note: null, completedBy: null, completedAt: null, newHire: false, asks: [], answers: null,
  step: 'Before joining', subtasks: [], links: [], work: work({ typeId: 'type-infra', typeName: 'Infra' }),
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

  it('starts a packet with contact details, the template’s assignees, approvers and an extra task (ONB-04, ONB-05, ONB-25)', async () => {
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
      { path: '/onboarding/packets/p1/suggestions', body: [] },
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
    // ONB-25: their mobile, a different approver for payroll, and an extra task with its own approver.
    await userEvent.type(within(form).getByLabelText('Mobile number'), '+91 98765 43210')
    await userEvent.selectOptions(within(form).getByLabelText('Approver for Payroll information'), 'fin-id')
    await userEvent.click(within(form).getByRole('button', { name: '+ Add a task' }))
    const extra = within(form).getByLabelText('Extra task 1')
    await userEvent.type(within(extra).getByLabelText('Task'), 'Sign the Sabre NDA')
    await userEvent.selectOptions(within(extra).getByLabelText('Done by'), 'it-id')
    await userEvent.selectOptions(within(extra).getByLabelText('Approved by'), 'fin-id')
    await userEvent.click(within(form).getByRole('button', { name: 'Start onboarding' }))

    const post = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!
    expect(JSON.parse(post[1]!.body as string)).toMatchObject({
      templateId: 'tpl1',
      applicationId: 'app1',
      newHireName: 'Asha Rao',
      joiningDate: '2027-01-11',
      newHirePhone: '+91 98765 43210',
      assignments: [
        { templateTaskId: 'tt1', assigneeId: 'fin-id', approverId: 'fin-id' },
        { templateTaskId: 'tt2', assigneeId: 'it-id', approverId: null },
      ],
      extraTasks: [{ title: 'Sign the Sabre NDA', typeId: 'type-fin', assigneeId: 'it-id', approverId: 'fin-id', fileIds: [] }],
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
        work: work({ approval: { ...work().approval, sentBackReason: 'Bank proof is blurry', sentBackAt: '2026-12-12T09:00:00Z' } }),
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
      { path: '/onboarding/approvals', body: { waiting: [], approvedByAi: [], superAdmin: false } },
      { method: 'PATCH', path: '/onboarding/packets/p1/tasks/t1', body: { ...mine.task, status: 'DONE' } },
    ])
    renderAt('/onboarding/my-tasks')

    expect(await screen.findByText('Payroll information')).toBeInTheDocument()
    expect(screen.getByText('Asha Rao')).toBeInTheDocument()
    // ONB-21: a task sent back shows why.
    expect(screen.getByText('Sent back: Bank proof is blurry')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Mark done' }))

    const patch = fetchMock.mock.calls.find(([, init]) => init?.method === 'PATCH')!
    expect(String(patch[0])).toBe('/api/v1/onboarding/packets/p1/tasks/t1')
    expect(JSON.parse(patch[1]!.body as string)).toEqual({ status: 'DONE' })
  })

  it('brings the task from the owner’s email into view, or says it is not theirs (ONB-46)', async () => {
    const mine = (id: string, title: string): MyTask => ({
      task: { ...laptopTask, id, title, assignee: finance },
      packetId: 'p1',
      newHireName: 'Asha Rao',
      jobTitle: null,
      clientName: null,
      joiningDate: '2027-01-11',
      fromNewHire: [],
    })
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: financeOwner },
      { path: '/onboarding/my-tasks', body: [mine('t1', 'Payroll information'), mine('t2', 'Laptop and accessories')] },
      { path: '/onboarding/approvals', body: { waiting: [], approvedByAi: [], superAdmin: false } },
    ])
    const { unmount } = renderAt('/onboarding/my-tasks?task=t2')
    await screen.findByText('Laptop and accessories')
    expect(document.getElementById('my-task-t2')).toHaveAttribute('aria-current', 'true')
    expect(document.getElementById('my-task-t1')).not.toHaveAttribute('aria-current')
    expect(screen.queryByText(/isn’t on your list/)).not.toBeInTheDocument()
    unmount()

    renderAt('/onboarding/my-tasks?task=gone')
    expect(await screen.findByText(/The task in your email isn’t on your list/)).toBeInTheDocument()
  })

  it('opens Onboarding Grove with the packet ready to bring in (ONB-48)', async () => {
    const there = 'https://onboarding.codewalnut.test/onboarding#move=made-up-code'
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: { ...coordinator, capabilities: [...coordinator.capabilities, 'SIGN_OFF_ONBOARDING'] } },
      { path: '/onboarding/options', body: options },
      { method: 'POST', path: '/onboarding/packets/p1/move', body: { code: 'made-up-code', expiresAt: '2026-12-26T10:15:00Z', link: there } },
      { path: '/onboarding/packets/p1/suggestions', body: [] },
      { path: '/onboarding/packets/p1', body: packet },
    ])
    const open = vi.spyOn(window, 'open').mockReturnValue(null)
    renderAt('/onboarding/packets/p1')
    await userEvent.click(await screen.findByRole('button', { name: 'Move to Onboarding Grove' }))
    await waitFor(() => expect(open).toHaveBeenCalledWith(there, '_self'))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    open.mockRestore()
  })

  it('gives an admin a code when it doesn’t know the address, and shows when the packet has moved (ONB-48)', async () => {
    const admin: Me = { ...coordinator, capabilities: [...coordinator.capabilities, 'SIGN_OFF_ONBOARDING'] }
    const link = 'https://onboarding.codewalnut.test/onboarding/packets/p1'
    const routes = [
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: admin },
      { path: '/onboarding/options', body: options },
      { method: 'POST', path: '/onboarding/packets/p1/move', body: { code: 'made-up-code', expiresAt: '2026-12-26T10:15:00Z', link: null } },
      { method: 'DELETE', path: '/onboarding/packets/p1/move', status: 204 },
      { path: '/onboarding/packets/p1/suggestions', body: [] },
      { path: '/onboarding/packets/p1', body: packet as unknown },
    ]
    const fetchMock = fakeFetch(routes)
    renderAt('/onboarding/packets/p1')

    await userEvent.click(await screen.findByRole('button', { name: 'Move to Onboarding Grove' }))
    const dialog = await screen.findByRole('dialog', { name: 'Move Asha Rao’s packet' })
    expect(await within(dialog).findByLabelText('Move code')).toHaveTextContent('made-up-code')
    expect(within(dialog).getByText(/Nobody is emailed/)).toBeInTheDocument()

    // It arrived there while the code was shown: closing it shows the locked copy.
    routes[6].body = {
      ...packet,
      summary: { ...packet.summary, status: 'CANCELLED', statusLabel: 'Moved to Onboarding Grove' },
      moved: { at: '2026-12-26T10:05:00Z', link },
    }
    await userEvent.click(within(dialog).getByRole('button', { name: 'Close' }))
    expect(await screen.findByRole('link', { name: 'Open it there' })).toHaveAttribute('href', link)
    expect(screen.queryByRole('button', { name: 'Edit details' })).not.toBeInTheDocument()

    vi.spyOn(window, 'confirm').mockReturnValue(true)
    await userEvent.click(screen.getByRole('button', { name: 'Use this copy again' }))
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === 'DELETE')).toBe(true)
  })

  it('offers the move only to admins, and points owners to tasks that moved (ONB-48)', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: coordinator },
      { path: '/onboarding/options', body: options },
      { path: '/onboarding/packets/p1/suggestions', body: [] },
      { path: '/onboarding/packets/p1', body: packet },
    ])
    const page = renderAt('/onboarding/packets/p1')
    expect(await screen.findByRole('button', { name: 'Edit details' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Move to Onboarding Grove' })).not.toBeInTheDocument()
    page.unmount()

    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: financeOwner },
      { path: '/onboarding/my-tasks', body: [] },
      { path: '/onboarding/moved-tasks', body: { count: 2, link: 'https://onboarding.codewalnut.test/onboarding/my-tasks' } },
      { path: '/onboarding/approvals', body: { waiting: [], approvedByAi: [], superAdmin: false } },
    ])
    renderAt('/onboarding/my-tasks?task=t1')
    expect(await screen.findByText(/2 of your tasks moved to Onboarding Grove/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Open them there' })).toHaveAttribute('href', 'https://onboarding.codewalnut.test/onboarding/my-tasks')
    expect(screen.queryByText(/isn’t on your list/)).not.toBeInTheDocument()
  })

  it('saves a task once, then emails its new owner (ONB-46)', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: coordinator },
      { path: '/onboarding/options', body: options },
      { path: '/onboarding/packets/p1/suggestions', body: [] },
      { method: 'PATCH', path: '/onboarding/packets/p1/tasks/t1', body: laptopTask },
      { method: 'PUT', path: '/onboarding/packets/p1/tasks/t1/assignee', body: { ...packet, tasks: [laptopTask] } },
      { method: 'POST', path: '/onboarding/packets/p1/tasks/t1/email-owner', body: { sent: ['Dev IT Owner'], notSent: [], connectGoogle: false } },
      { path: '/onboarding/packets/p1', body: { ...packet, tasks: [laptopTask] } },
    ])
    const changes = () =>
      fetchMock.mock.calls.filter(([, init]) => init?.method && init.method !== 'GET').map(([url, init]) => [init!.method, String(url).split('/p1/')[1]])
    renderAt('/onboarding/packets/p1')

    const row = await screen.findByRole('button', { name: /Laptop and accessories/ })
    await userEvent.click(row)
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled()

    await userEvent.type(screen.getByLabelText('What to do'), 'MacBook Pro, 16 GB')
    await userEvent.selectOptions(screen.getByLabelText('Assignee for Laptop and accessories'), 'it-id')
    // Nothing is sent while filling it in, and closing the task keeps what was typed.
    expect(changes()).toEqual([])
    await userEvent.click(row)
    expect(row).toHaveTextContent('Not saved')
    await userEvent.click(row)
    expect(screen.getByLabelText('What to do')).toHaveValue('MacBook Pro, 16 GB')

    await userEvent.click(screen.getByRole('button', { name: 'Save and email Dev' }))
    expect(await screen.findByText('Saved. Emailed Dev IT Owner.')).toBeInTheDocument()
    expect(changes()).toEqual([
      ['PATCH', 'tasks/t1'],
      ['PUT', 'tasks/t1/assignee'],
      ['POST', 'tasks/t1/email-owner'],
    ])
    const patch = fetchMock.mock.calls.find(([, init]) => init?.method === 'PATCH')!
    expect(JSON.parse(patch[1]!.body as string)).toEqual({ description: 'MacBook Pro, 16 GB' })
  })

  it('shows the invite that was not sent and sends it again (ONB-17)', async () => {
    const newHireTask = {
      id: 't9', position: 1, title: 'Your payroll details', description: null, category: 'PAYROLL' as const,
      categoryLabel: 'Payroll', assignee: null, dueDate: '2027-01-04', overdue: false, status: 'TODO' as const,
      statusLabel: 'To do', note: null, completedBy: null, completedAt: null, newHire: true, asks: [], answers: null,
      work: work(),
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
      { path: '/onboarding/packets/p1/suggestions', body: [] },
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

  it('approves in one go only the tasks whose every check passed (ONB-21)', async () => {
    const admin: Me = {
      ...coordinator,
      id: 'admin-id',
      email: 'admin@codewalnut.test',
      roles: ['ADMIN'],
      capabilities: ['MANAGE_ONBOARDING', 'WORK_ONBOARDING_TASKS', 'SIGN_OFF_ONBOARDING'],
      navigation: [{ key: 'onboarding-approvals', label: 'Onboarding approvals', path: '/onboarding/approvals' }],
    }
    const waitingTask = (id: string, title: string, passed: boolean): Task => ({
      id, position: 1, title, description: null, category: 'PAYROLL', categoryLabel: 'Finance', assignee: finance,
      dueDate: null, overdue: false, status: 'WAITING_APPROVAL', statusLabel: 'Waiting for approval', note: 'Done',
      completedBy: finance, completedAt: '2026-12-12T08:00:00Z', newHire: false, asks: [], answers: null,
      work: work({
        approval: {
          ...work().approval, submittedAt: '2026-12-12T08:00:00Z', verdict: passed ? 'All checks passed.' : 'One check failed.',
          checkedByAi: true, checks: [{ check: 'Salary account added', passed, reason: passed ? 'In the note' : 'Not mentioned' }],
          canApprove: true,
        },
      }),
    })
    const item = (task: Task) => ({ task, packetId: 'p1', packetName: null, newHireName: 'Asha Rao', clientName: 'Sabre', joiningDate: '2027-01-11', waitingDays: 0, escalated: false })
    const inbox: ApprovalInbox = {
      waiting: [item(waitingTask('t1', 'Payroll set up', true)), item(waitingTask('t2', 'PF registration', false))],
      approvedByAi: [],
      superAdmin: true,
    }
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: admin },
      { method: 'POST', path: '/onboarding/approvals/approve-many', body: { ...inbox, waiting: [inbox.waiting[1]] } },
      { path: '/onboarding/approvals', body: inbox },
    ])
    renderAt('/onboarding/approvals')

    expect(await screen.findByText('Payroll set up')).toBeInTheDocument()
    expect(screen.getByText('Not mentioned', { exact: false })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Approve all 1 that passed checks' }))

    const post = fetchMock.mock.calls.find(([url]) => String(url).endsWith('/approve-many'))!
    expect(JSON.parse(post[1]!.body as string)).toEqual({ taskIds: ['t1'] })
    await screen.findByText('Waiting for approval (1)')
    expect(screen.queryByText('Payroll set up')).not.toBeInTheDocument()
  })

  it('drafts tasks from a sentence and adds only the ones kept (ONB-23)', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: coordinator },
      { path: '/onboarding/options', body: options },
      {
        method: 'POST', path: '/onboarding/packets/p1/tasks/draft',
        body: { ai: true, tasks: [
          { title: 'Sabre VPN', description: null, typeId: 'type-infra', assigneeId: 'it-id', dueDate: '2027-01-08', doneMeans: 'VPN login works' },
          { title: 'Sabre security course', description: null, typeId: null, assigneeId: null, dueDate: null, doneMeans: null },
        ] },
      },
      { method: 'POST', path: '/onboarding/packets/p1/tasks', body: packet },
      { path: '/onboarding/packets/p1/suggestions', body: [] },
      { path: '/onboarding/packets/p1', body: packet },
    ])
    renderAt('/onboarding/packets/p1')

    await userEvent.click(await screen.findByRole('button', { name: /^\+ Add tasks to/ }))
    await userEvent.type(await screen.findByLabelText('Describe the tasks'), 'Add Sabre VPN and the Sabre security course')
    await userEvent.click(screen.getByRole('button', { name: 'Draft tasks' }))
    expect(await screen.findByText('Sabre VPN')).toBeInTheDocument()
    await userEvent.click(screen.getAllByRole('checkbox')[1])
    await userEvent.click(screen.getByRole('button', { name: 'Add 1 task' }))

    const adds = fetchMock.mock.calls.filter(([url, init]) => String(url).endsWith('/onboarding/packets/p1/tasks') && init?.method === 'POST')
    expect(adds).toHaveLength(1)
    expect(JSON.parse(adds[0][1]!.body as string)).toMatchObject({ title: 'Sabre VPN', typeId: 'type-infra', assigneeId: 'it-id', doneMeans: 'VPN login works' })
  })

  it('lets an admin sign off Day 1 once everything is done (ONB-22)', async () => {
    const ready: Packet = {
      ...packet,
      readiness: { ...readiness, done: 2, open: 0, approvedByPeople: 1, approvedByAi: 1, ready: true, canSignOff: true, summary: ['2 of 2 tasks done', '1 approved on the AI’s checks', '1 approved by a person'] },
    }
    const signed: Packet = { ...ready, readiness: { ...ready.readiness, canSignOff: false, signedOffAt: '2026-12-12T10:00:00Z', signedOffBy: { id: 'admin-id', name: 'Dev Admin', email: 'admin@codewalnut.test' } } }
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: coordinator },
      { path: '/onboarding/options', body: options },
      { method: 'POST', path: '/onboarding/packets/p1/sign-off', body: signed },
      { path: '/onboarding/packets/p1/suggestions', body: [] },
      { path: '/onboarding/packets/p1', body: ready },
    ])
    renderAt('/onboarding/packets/p1')

    const card = await screen.findByLabelText('Day-1 readiness')
    expect(within(card).getByText('1 approved on the AI’s checks')).toBeInTheDocument()
    await userEvent.click(within(card).getByRole('button', { name: 'Sign off Day 1' }))
    expect(fetchMock.mock.calls.some(([url, init]) => String(url).endsWith('/sign-off') && init?.method === 'POST')).toBe(true)
    expect(await within(card).findByText(/Signed off for Day 1 by Dev Admin/)).toBeInTheDocument()
  })

  it('shows a step as compact rows and adds a video link to a task (ONB-40)', async () => {
    const laptop = {
      id: 't1', position: 0, title: 'Order the laptop', description: null, category: 'IT_EQUIPMENT', categoryLabel: 'IT equipment',
      assignee: { id: 'it-id', name: 'Priya IT', email: 'it@codewalnut.test' }, dueDate: '2027-01-08', overdue: false,
      status: 'TODO', statusLabel: 'To do', note: null, completedBy: null, completedAt: null, newHire: false, asks: [], answers: null,
      step: 'Before joining', subtasks: [], links: [],
      work: {
        typeId: null, typeName: 'General', doneMeans: null, approvalOverride: null, approverOverrideId: null, files: [],
        approval: {
          level: 'NONE', levelLabel: 'No approval', approver: null, backupApprover: null, adminsApprove: false, submittedAt: null,
          verdict: null, checkedByAi: false, checks: [], approvedBy: null, approvedByAi: false, approvedAt: null, undoUntil: null,
          sentBackReason: null,
        },
      },
    } as unknown as Packet['tasks'][number]
    const withTask: Packet = { ...packet, tasks: [laptop] }
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: coordinator },
      { path: '/onboarding/options', body: options },
      { path: '/onboarding/packets/p1/suggestions', body: [] },
      { method: 'PATCH', path: `/onboarding/packets/p1/tasks/${withTask.tasks[0].id}`, body: withTask.tasks[0] },
      { path: '/onboarding/packets/p1', body: withTask },
    ])
    renderAt('/onboarding/packets/p1')

    const first = withTask.tasks[0]
    const row = await screen.findByRole('button', { name: new RegExp(first.title) })
    expect(row).toHaveAttribute('aria-expanded', 'false')
    expect(screen.queryByLabelText(`Link for ${first.title}`)).not.toBeInTheDocument()
    await userEvent.click(row)
    await userEvent.click(await screen.findByRole('button', { name: '+ Add a link or video' }))
    await userEvent.type(screen.getByLabelText(`Link for ${first.title}`), 'https://www.loom.com/share/abc')
    await userEvent.type(screen.getByLabelText(`Link name for ${first.title}`), 'Laptop setup')
    await userEvent.click(screen.getByRole('button', { name: 'Add' }))

    const patches = fetchMock.mock.calls.filter(([, init]) => init?.method === 'PATCH')
    expect(JSON.parse(patches.at(-1)![1]!.body as string)).toEqual({ links: [{ label: 'Laptop setup', url: 'https://www.loom.com/share/abc' }] })
  })
})
