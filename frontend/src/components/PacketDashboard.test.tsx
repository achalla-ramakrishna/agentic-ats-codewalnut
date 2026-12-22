import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Packet, Task } from '../api/onboarding'
import { fakeFetch } from '../test/fakeFetch'
import { daysUntil, PacketDashboard } from './PacketDashboard'

function task(id: string, over: Partial<Task>): Task {
  return {
    id, position: 0, title: id, description: null, category: 'OTHER', categoryLabel: 'Other', assignee: null, dueDate: null,
    overdue: false, status: 'TODO', statusLabel: 'To do', note: null, completedBy: null, completedAt: null, newHire: false, asks: [],
    answers: null, step: 'Before joining', subtasks: [], links: [],
    work: {
      typeId: null, typeName: 'General', doneMeans: null, approvalOverride: null, approverOverrideId: null, files: [],
      approval: {
        level: 'NONE', levelLabel: 'No approval', approver: null, backupApprover: null, adminsApprove: false, submittedAt: null,
        verdict: null, checkedByAi: false, checks: [], approvedBy: null, approvedByAi: false, approvedAt: null, undoUntil: null,
        sentBackReason: null,
      },
    },
    ...over,
  } as Task
}

const it_ = { id: 'it', name: 'Priya IT', email: 'it@codewalnut.test' }
const packet = {
  summary: { id: 'p1', newHireName: 'Meera', joiningDate: null, done: 1, total: 4 },
  tasks: [
    task('Laptop', { assignee: it_, overdue: true, dueDate: '2026-12-01' }),
    task('VPN', { assignee: it_, status: 'DONE', statusLabel: 'Done' }),
    task('Payroll', { status: 'WAITING_APPROVAL', statusLabel: 'Waiting for approval', step: 'First week', assignee: it_ }),
    task('Bank details', { newHire: true, step: 'First week' }),
  ],
  invite: { status: 'SENT', sentAt: '2026-12-10T05:00:00Z', sentTo: 'meera@example.com' },
  newHireLastSeenAt: null,
} as unknown as Packet

describe('PacketDashboard (ONB-44)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows progress by step and owner and what needs attention', async () => {
    fakeFetch([
      { path: '/onboarding/packets/p1/induction', body: { sessions: [{ status: 'HELD' }, { status: 'PLANNED' }] } },
      {
        path: '/onboarding/autopilot',
        body: { rules: {}, ownerEmail: 'hr@x', account: null, recent: [
          { id: 'a', packetId: 'p1', kind: 'ESCALATE', label: 'Escalated', status: 'DONE', detail: 'Escalated: Laptop is 3 days overdue', createdAt: '2026-12-04T00:00:00Z' },
          { id: 'b', packetId: 'other', kind: 'ESCALATE', label: 'Escalated', status: 'DONE', detail: 'Someone else', createdAt: '2026-12-04T00:00:00Z' },
        ] },
      },
    ])
    render(<PacketDashboard packet={packet} />)
    expect(screen.getByText('25%')).toBeInTheDocument()
    expect(screen.getByLabelText('Before joining: 1 of 2 done')).toBeInTheDocument()
    expect(screen.getByLabelText('Priya IT: 1 of 3 done')).toBeInTheDocument()
    expect(screen.getByLabelText('New hire: 0 of 1 done')).toBeInTheDocument()
    expect(screen.getByText(/Overdue \(was due/)).toBeInTheDocument()
    expect(screen.getByText('Waiting for approval')).toBeInTheDocument()
    expect(screen.getByText(/1 of their steps open/)).toBeInTheDocument()
    expect(await screen.findByText(/1 held · 0 scheduled · 1 to schedule/)).toBeInTheDocument()
    expect(await screen.findByText(/Escalated: Laptop is 3 days overdue/)).toBeInTheDocument()
    expect(screen.queryByText(/Someone else/)).not.toBeInTheDocument()
  })

  it('counts days to joining', () => {
    expect(daysUntil('2026-12-25', new Date(2026, 11, 22))).toBe(3)
    expect(daysUntil('2026-12-20', new Date(2026, 11, 22))).toBe(-2)
    expect(daysUntil(null)).toBeNull()
  })
})
