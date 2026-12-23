import { describe, expect, it } from 'vitest'
import { NEW_HIRE, type Task } from '../api/onboarding'
import { taskChanges } from './taskDraft'

const task = {
  id: 't1',
  title: 'Laptop and accessories',
  description: 'MacBook Pro',
  assignee: { id: 'it-id', name: 'Dev IT Owner', email: 'it@codewalnut.test' },
  dueDate: '2027-01-08',
  status: 'TODO',
  note: null,
  newHire: false,
  step: 'Before joining',
  subtasks: [{ id: 's1', title: 'Order it', done: true, doneBy: null, doneAt: null }],
  work: { typeId: 'type-infra', doneMeans: null },
} as unknown as Task

describe('taskChanges (ONB-46)', () => {
  it('finds nothing to save when fields are untouched, put back, or only padded with spaces', () => {
    for (const draft of [{}, { title: ' Laptop and accessories ' }, { checklist: 'Order it\n\n' }, { step: '  ' }])
      expect(taskChanges(task, draft)).toEqual({ update: {}, dirty: false, emailsOwner: false })
  })

  it('emails the owner when the task is new to them or what they have to do changed', () => {
    expect(taskChanges(task, { assignee: 'fin-id' })).toEqual({ update: {}, assignTo: 'fin-id', dirty: true, emailsOwner: true })
    expect(taskChanges(task, { description: 'MacBook Air', dueDate: '' })).toEqual({
      update: { description: 'MacBook Air', clearDueDate: true },
      dirty: true,
      emailsOwner: true,
    })
    expect(taskChanges(task, { checklist: 'Order it\nShip it' }).update).toEqual({ subtasks: ['Order it', 'Ship it'] })
  })

  it('saves without an email when there is nobody to tell or nothing new for them', () => {
    expect(taskChanges(task, { note: 'Ordered', step: 'Day 1' })).toMatchObject({ dirty: true, emailsOwner: false })
    expect(taskChanges(task, { assignee: '' })).toMatchObject({ assignTo: null, emailsOwner: false })
    expect(taskChanges(task, { assignee: NEW_HIRE })).toMatchObject({ assignTo: NEW_HIRE, emailsOwner: false })
    expect(taskChanges(task, { description: 'MacBook Air', status: 'DONE' })).toMatchObject({ dirty: true, emailsOwner: false })
  })
})
