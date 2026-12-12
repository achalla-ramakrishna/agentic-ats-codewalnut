import { api } from './client'

/** Onboarding (ONB): templates of tasks, one packet per new hire, tasks assigned to people. */

export type Category = 'PAPERWORK' | 'PAYROLL' | 'INSURANCE' | 'IT_EQUIPMENT' | 'ACCESS' | 'TEAM' | 'TRAINING' | 'CLIENT' | 'OTHER'
export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'DONE' | 'NOT_NEEDED'
export type PacketStatus = 'ACTIVE' | 'COMPLETED' | 'CANCELLED'

export interface Person {
  id: string
  name: string | null
  email: string
}

export interface Option {
  id: string
  label: string
}

export interface OnboardingOptions {
  assignees: Person[]
  categories: Option[]
  statuses: Option[]
}

export interface TemplateTask {
  id: string
  position: number
  title: string
  description: string | null
  category: Category
  categoryLabel: string
  defaultAssignee: Person | null
  dueOffsetDays: number | null
}

export interface TemplateSummary {
  id: string
  name: string
  description: string | null
  active: boolean
  taskCount: number
  updatedAt: string
}

export interface Template {
  id: string
  name: string
  description: string | null
  active: boolean
  tasks: TemplateTask[]
}

export interface TemplateTaskInput {
  title: string
  description?: string | null
  category: Category
  defaultAssigneeId?: string | null
  dueOffsetDays?: number | null
}

export interface SaveTemplate {
  name: string
  description?: string | null
  active?: boolean
  tasks: TemplateTaskInput[]
}

export interface OfferedCandidate {
  applicationId: string
  name: string
  email: string | null
  jobTitle: string
  clientName: string | null
  stage: string
  stageLabel: string
  updatedAt: string
}

export interface Task {
  id: string
  position: number
  title: string
  description: string | null
  category: Category
  categoryLabel: string
  assignee: Person | null
  dueDate: string | null
  overdue: boolean
  status: TaskStatus
  statusLabel: string
  note: string | null
  completedBy: Person | null
  completedAt: string | null
}

export interface PacketSummary {
  id: string
  newHireName: string
  jobTitle: string | null
  clientName: string | null
  joiningDate: string | null
  templateName: string | null
  status: PacketStatus
  statusLabel: string
  done: number
  total: number
  unassigned: number
  overdue: number
  createdBy: Person | null
  createdAt: string
}

export interface Packet {
  summary: PacketSummary
  newHireEmail: string | null
  applicationId: string | null
  tasks: Task[]
}

export interface CreatePacket {
  templateId: string
  applicationId?: string | null
  newHireName?: string
  newHireEmail?: string
  jobTitle?: string
  clientName?: string
  joiningDate?: string | null
  assignments?: { templateTaskId: string; assigneeId: string | null }[]
}

export interface UpdatePacket {
  newHireName: string
  newHireEmail?: string | null
  jobTitle?: string | null
  clientName?: string | null
  joiningDate?: string | null
}

export interface UpdateTask {
  status?: TaskStatus
  note?: string
  title?: string
  description?: string
  dueDate?: string
  clearDueDate?: boolean
}

export interface MyTask {
  task: Task
  packetId: string
  newHireName: string
  jobTitle: string | null
  clientName: string | null
  joiningDate: string | null
}

export const STATUS_LABEL: Record<TaskStatus, string> = {
  TODO: 'To do',
  IN_PROGRESS: 'In progress',
  DONE: 'Done',
  NOT_NEEDED: 'Not needed',
}

export const isFinished = (status: TaskStatus) => status === 'DONE' || status === 'NOT_NEEDED'

export const personLabel = (p: Person | null) => (p ? (p.name ?? p.email) : 'Unassigned')

/** "Due 5 days before joining", "Due on joining day", "Due 3 days after joining". */
export function offsetLabel(days: number | null | undefined): string {
  if (days === null || days === undefined) return 'No due date'
  if (days === 0) return 'On joining day'
  const n = Math.abs(days)
  return `${n} day${n === 1 ? '' : 's'} ${days < 0 ? 'before' : 'after'} joining`
}

export function formatDate(iso: string | null): string {
  if (!iso) return '—'
  const [y, m, d] = iso.split('-').map(Number)
  return new Date(y, m - 1, d).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })
}

const json = (body: unknown) => JSON.stringify(body)

export const getOptions = () => api<OnboardingOptions>('/onboarding/options')
export const listTemplates = () => api<TemplateSummary[]>('/onboarding/templates')
export const getTemplate = (id: string) => api<Template>(`/onboarding/templates/${id}`)
export const createTemplate = (input: SaveTemplate) => api<Template>('/onboarding/templates', { method: 'POST', body: json(input) })
export const updateTemplate = (id: string, input: SaveTemplate) =>
  api<Template>(`/onboarding/templates/${id}`, { method: 'PUT', body: json(input) })

export const listReady = () => api<OfferedCandidate[]>('/onboarding/ready')
export const listPackets = () => api<PacketSummary[]>('/onboarding/packets')
export const getPacket = (id: string) => api<Packet>(`/onboarding/packets/${id}`)
export const createPacket = (input: CreatePacket) => api<Packet>('/onboarding/packets', { method: 'POST', body: json(input) })
export const updatePacket = (id: string, input: UpdatePacket) =>
  api<Packet>(`/onboarding/packets/${id}`, { method: 'PUT', body: json(input) })
export const cancelPacket = (id: string) => api<Packet>(`/onboarding/packets/${id}/cancel`, { method: 'POST' })
export const addTask = (
  packetId: string,
  input: { title: string; description?: string; category: Category; assigneeId?: string | null; dueDate?: string | null },
) => api<Packet>(`/onboarding/packets/${packetId}/tasks`, { method: 'POST', body: json(input) })
export const assignTask = (packetId: string, taskId: string, assigneeId: string | null) =>
  api<Packet>(`/onboarding/packets/${packetId}/tasks/${taskId}/assignee`, { method: 'PUT', body: json({ assigneeId }) })
export const updateTask = (packetId: string, taskId: string, input: UpdateTask) =>
  api<Task>(`/onboarding/packets/${packetId}/tasks/${taskId}`, { method: 'PATCH', body: json(input) })
export const myTasks = () => api<MyTask[]>('/onboarding/my-tasks')

/** ONB-15: the onboarding dashboard. */
export interface HireProgress {
  packetId: string
  newHireName: string | null
  jobTitle: string | null
  clientName: string | null
  joiningDate: string | null
  daysToJoin: number
  percentComplete: number
  openTasks: number
  overdueTasks: number
  behind: boolean
  reason: string | null
}

export interface OnboardingDashboard {
  overall: {
    activePackets: number
    tasks: number
    finishedTasks: number
    percentComplete: number
    overdueTasks: number
    unassignedTasks: number
    completedLast30Days: number
  }
  joiningSoon: HireProgress[]
  atRisk: HireProgress[]
  timeToOnboard: { completedPackets: number; medianDays: number | null; fastestDays: number | null; slowestDays: number | null }
  byCategory: { category: string; label: string; openTasks: number; overdueTasks: number; averageDaysToFinish: number | null }[]
  byOwner: { userId: string; name: string | null; email: string | null; openTasks: number; overdueTasks: number }[]
  byClient: { clientName: string | null; activePackets: number; percentComplete: number; overdueTasks: number }[]
}

export const getDashboard = () => api<OnboardingDashboard>('/onboarding/dashboard')
