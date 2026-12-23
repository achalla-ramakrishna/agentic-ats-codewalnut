import { isFinished, NEW_HIRE, type Task, type TaskStatus, type UpdateTask } from '../api/onboarding'
import { linesOf } from './Steps'

/** The parts of a packet task a coordinator edits and then saves together (ONB-46). */
export interface TaskFields {
  title: string
  step: string
  typeId: string
  /** A person's id, NEW_HIRE, or empty when unassigned. */
  assignee: string
  dueDate: string
  status: TaskStatus
  description: string
  /** One item per line. */
  checklist: string
  doneMeans: string
  note: string
}

/** What has been typed and not saved yet: only the fields that were touched. */
export type TaskDraft = Partial<TaskFields>

export interface TaskChanges {
  update: UpdateTask
  /** The new "Done by" when it changed: a person's id, NEW_HIRE, or null for nobody. */
  assignTo?: string | null
  dirty: boolean
  /** Saving emails the staff member who does the task: it is new to them, or what they have to do changed. */
  emailsOwner: boolean
}

export const savedFields = (task: Task): TaskFields => ({
  title: task.title,
  step: task.step ?? '',
  typeId: task.work.typeId ?? '',
  assignee: task.newHire ? NEW_HIRE : (task.assignee?.id ?? ''),
  dueDate: task.dueDate ?? '',
  status: task.status,
  description: task.description ?? '',
  checklist: (task.subtasks ?? []).map((s) => s.title).join('\n'),
  doneMeans: task.work.doneMeans ?? '',
  note: task.note ?? '',
})

/** Compares a draft with the saved task: what to send, and whether saving emails the owner (ONB-46). */
export function taskChanges(task: Task, draft: TaskDraft): TaskChanges {
  const saved = savedFields(task)
  const now = { ...saved, ...draft }
  const changed = (field: keyof TaskFields) => now[field].trim() !== saved[field].trim()

  const update: UpdateTask = {}
  if (changed('title')) update.title = now.title.trim()
  if (changed('step') && now.step.trim()) update.step = now.step.trim()
  if (changed('typeId') && now.typeId) update.typeId = now.typeId
  if (changed('dueDate')) {
    if (now.dueDate) update.dueDate = now.dueDate
    else update.clearDueDate = true
  }
  if (changed('description')) update.description = now.description.trim()
  if (linesOf(now.checklist).join('\n') !== linesOf(saved.checklist).join('\n')) update.subtasks = linesOf(now.checklist)
  if (changed('doneMeans')) update.doneMeans = now.doneMeans.trim()
  if (changed('note')) update.note = now.note.trim()
  if (changed('status')) update.status = now.status

  const reassigned = changed('assignee')
  const hasStaffOwner = now.assignee !== '' && now.assignee !== NEW_HIRE
  const stillToDo = !isFinished(now.status) && now.status !== 'WAITING_APPROVAL'
  const workChanged = (['title', 'dueDate', 'clearDueDate', 'description', 'subtasks', 'doneMeans'] as const).some(
    (field) => update[field] !== undefined,
  )
  return {
    update,
    ...(reassigned ? { assignTo: now.assignee || null } : {}),
    dirty: reassigned || Object.keys(update).length > 0,
    emailsOwner: hasStaffOwner && stillToDo && (reassigned || workChanged),
  }
}
