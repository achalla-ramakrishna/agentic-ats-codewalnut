import { api } from './client'
import type { Answer, Ask } from './onboarding'

/** The new hire's own portal (ONB-11, ONB-16): their joining, their steps, and answers to their questions. */

export interface Contact {
  name: string | null
  email: string
}

export interface YourTask {
  id: string
  title: string
  description: string | null
  categoryLabel: string
  dueDate: string | null
  overdue: boolean
  done: boolean
  asks: Ask[]
  answers: Answer[]
  whoSees: string
  /** ONB-20: given in full, and someone at the company is checking it. */
  beingChecked?: boolean
  /** Why the company asked for a change; shown until it is redone. */
  sentBackReason?: string | null
  /** ONB-26: the step (tab) the task sits in. */
  step?: string
  /** ONB-27: the checklist; ticking the last item finishes the step. */
  subtasks?: { id: string; title: string; done: boolean }[]
}

export interface TeamTask {
  title: string
  categoryLabel: string
  owner: string | null
  done: boolean
  statusLabel: string
  dueDate: string | null
}

export interface Welcome {
  packetId: string
  companyName: string | null
  firstName: string | null
  jobTitle: string | null
  clientName: string | null
  joiningDate: string | null
  daysToJoin: number | null
  percentComplete: number
  completed: boolean
  contact: Contact | null
  nextTaskId: string | null
  yourTasks: YourTask[]
  teamTasks: TeamTask[]
  suggestedQuestions: string[]
  /** ONB-29: the Induction Program, when the packet has one. */
  induction?: import('./induction').HireInduction | null
}

export interface Proposed {
  key: string
  label: string
  value: string
}

/** What was read from an upload or message; nothing is saved until confirmed. */
export interface Reading {
  values: Proposed[]
  documentKey: string | null
  note: string | null
  ai: boolean
}

export interface Source {
  id: string
  title: string
}

export interface AskAnswer {
  answer: string
  sources: Source[]
  confident: boolean
  handOff: Contact | null
  ai: boolean
}

export interface Turn {
  fromNewHire: boolean
  text: string
}

/**
 * movedTo (ONB-37): this email no longer opens the portal; sign in with one of these instead.
 * newAddress (ONB-48): the onboarding is in Onboarding Grove now.
 */
export const getPortal = () => api<{ packets: Welcome[]; movedTo?: string[]; newAddress?: string | null }>('/portal/onboarding')

export function readForTask(taskId: string, input: { file?: File; text?: string }) {
  const body = new FormData()
  if (input.file) body.append('file', input.file)
  if (input.text) body.append('text', input.text)
  return api<Reading>(`/portal/onboarding/tasks/${taskId}/read`, { method: 'POST', body })
}

export function uploadForTask(taskId: string, key: string, file: File) {
  const body = new FormData()
  body.append('key', key)
  body.append('file', file)
  return api<YourTask>(`/portal/onboarding/tasks/${taskId}/documents`, { method: 'POST', body })
}

export const saveAnswers = (taskId: string, values: Record<string, string>) =>
  api<YourTask>(`/portal/onboarding/tasks/${taskId}/answers`, { method: 'PUT', body: JSON.stringify({ values }) })

export const askQuestion = (packetId: string, question: string, history: Turn[]) =>
  api<AskAnswer>(`/portal/onboarding/packets/${packetId}/ask`, {
    method: 'POST',
    body: JSON.stringify({ question, history: history.slice(-12) }),
  })

/** ONB-27: tick one item of a checklist. */
export const tickItem = (taskId: string, subtaskId: string, done: boolean) =>
  api<YourTask>(`/portal/onboarding/tasks/${taskId}/subtasks/${subtaskId}`, { method: 'PUT', body: JSON.stringify({ done }) })

/** "I've done this", for a step with nothing to give or tick. */
export const markDone = (taskId: string) => api<YourTask>(`/portal/onboarding/tasks/${taskId}/done`, { method: 'POST' })
