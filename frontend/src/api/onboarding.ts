import { api } from './client'

/** Onboarding (ONB): templates of tasks, one packet per new hire, tasks assigned to people. */

export type Category = 'PAPERWORK' | 'PAYROLL' | 'INSURANCE' | 'IT_EQUIPMENT' | 'ACCESS' | 'TEAM' | 'TRAINING' | 'CLIENT' | 'OTHER'
export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'WAITING_APPROVAL' | 'DONE' | 'NOT_NEEDED'
export type ApprovalLevel = 'NONE' | 'AI_CHECKED' | 'HUMAN'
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
  types: TaskType[]
  approvalLevels: Option[]
  /** The company's clients, to pick from (ATS clients and earlier packets). */
  clients?: string[]
  /** ONB-35: people with the Onboarding mentor role (and admins). */
  mentors?: Person[]
}

/** ONB-18: a company's kinds of task, each with how much approval it needs and who approves. */
export interface TaskType {
  id: string
  name: string
  kind: Category
  kindLabel: string
  approvalLevel: ApprovalLevel
  approvalLabel: string
  /** null = the company's admins approve. */
  approver: Person | null
  backupApprover: Person | null
  active: boolean
  position: number
}

export interface SaveTaskType {
  name: string
  kind: Category
  approvalLevel: ApprovalLevel
  approverId?: string | null
  backupApproverId?: string | null
  active?: boolean
}

/** ONB-19: REFERENCE = a form or policy from the template; EVIDENCE = proof of the work. */
export interface TaskFile {
  id: string
  name: string
  contentType: string
  size: number
  kind: 'REFERENCE' | 'EVIDENCE' | null
  addedBy: string | null
  addedAt: string | null
}

export interface Check {
  check: string
  passed: boolean
  reason: string | null
}

/** ONB-20, ONB-21: where a task's approval stands. */
export interface Approval {
  level: ApprovalLevel
  levelLabel: string
  approver: Person | null
  backupApprover: Person | null
  adminsApprove: boolean
  submittedAt: string | null
  verdict: string | null
  checkedByAi: boolean
  checks: Check[]
  approvedBy: Person | null
  approvedByAi: boolean
  approvedAt: string | null
  undoUntil: string | null
  sentBackReason: string | null
  sentBackAt: string | null
  canApprove: boolean
  canUndo: boolean
}

export interface TaskWork {
  typeId: string | null
  typeName: string
  doneMeans: string | null
  approvalOverride: ApprovalLevel | null
  approverOverrideId: string | null
  files: TaskFile[]
  approval: Approval
}

export interface Readiness {
  total: number
  done: number
  notNeeded: number
  waiting: number
  open: number
  approvedByAi: number
  approvedByPeople: number
  sentBack: number
  ready: boolean
  summary: string[]
  signedOffAt: string | null
  signedOffBy: Person | null
  canSignOff: boolean
}

export interface ApprovalItem {
  task: Task
  packetId: string
  packetName: string | null
  newHireName: string
  clientName: string | null
  joiningDate: string | null
  waitingDays: number
  escalated: boolean
}

export interface ApprovalInbox {
  waiting: ApprovalItem[]
  approvedByAi: ApprovalItem[]
  superAdmin: boolean
}

export interface DraftTask {
  title: string
  description: string | null
  typeId: string | null
  assigneeId: string | null
  dueDate: string | null
  doneMeans: string | null
}

export interface Suggestion {
  title: string
  typeId: string | null
  typeName: string
  description: string | null
  doneMeans: string | null
  seenIn: number
  ofPackets: number
}

/** ONB-11: what a task done by the new hire asks for. ID numbers are never asked as text, only as documents. */
export type AskType = 'TEXT' | 'LONG_TEXT' | 'DATE' | 'DOCUMENT'

export interface Ask {
  key: string
  label: string
  hint: string | null
  type: AskType
  documentKind: string | null
  documentLabel: string | null
  required: boolean
}

export interface AskInput {
  key?: string | null
  label: string
  hint?: string | null
  type: AskType
  documentKind?: string | null
  required?: boolean
}

/** A confirmed answer from the new hire; for a document, value is the file name. */
export interface Answer {
  key: string
  label: string
  type: AskType
  value: string
  documentId: string | null
  documentKind: string | null
}

/** Documents a new hire can be asked for. */
export const NEW_HIRE_DOCUMENTS: { kind: string; label: string }[] = [
  { kind: 'PHOTO', label: 'Passport-size photo' },
  { kind: 'DEGREE_CERTIFICATE', label: 'Degree certificate / marksheet' },
  { kind: 'AADHAAR', label: 'Aadhaar card (masked)' },
  { kind: 'PAN', label: 'PAN card' },
  { kind: 'BANK_PROOF', label: 'Cancelled cheque / passbook' },
  { kind: 'OTHER', label: 'Other document' },
]

export const ASK_TYPE_LABEL: Record<AskType, string> = {
  TEXT: 'Short answer',
  LONG_TEXT: 'Longer answer',
  DATE: 'Date',
  DOCUMENT: 'Document',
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
  newHire: boolean
  asks: Ask[]
  typeId: string | null
  doneMeans: string | null
  /** Overrides the type's approval level; null = the type's. */
  approvalLevel: ApprovalLevel | null
  approver: Person | null
  files: TaskFile[]
  /** ONB-26: the step (tab) the task sits in. */
  step?: string
  /** ONB-27: the checklist's items; for the Induction Program, its sessions. */
  subtasks?: string[]
  /** ONB-29: the Induction Program. */
  induction?: boolean
  /** ONB-36: for the Induction Program, each session with what it covers and its materials. */
  sessions?: TemplateSession[]
  /** ONB-37: the task that creates the new hire's company email asks its owner for the address. */
  workEmail?: boolean
}

/** ONB-36: an induction session as a template sets it up; every new hire gets its materials. */
export interface TemplateSession {
  title: string
  description: string | null
  files: TaskFile[]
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
  category?: Category | null
  typeId?: string | null
  doneMeans?: string | null
  approvalLevel?: ApprovalLevel | null
  approverId?: string | null
  fileIds?: string[]
  defaultAssigneeId?: string | null
  dueOffsetDays?: number | null
  newHire?: boolean
  asks?: AskInput[]
  step?: string | null
  subtasks?: string[]
  /** ONB-36: the Induction Program's sessions. */
  sessions?: { title: string; description: string | null; fileIds: string[] }[]
  induction?: boolean
  workEmail?: boolean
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
  /** Done by the new hire in their portal (ONB-11), not assigned to staff. */
  newHire: boolean
  asks: Ask[]
  /** What the new hire shared; null when you may not see it. */
  answers: Answer[] | null
  work: TaskWork
  /** ONB-26: the step (tab) the task sits in. */
  step?: string
  /** ONB-27: the checklist. */
  subtasks?: Subtask[]
  /** ONB-29: the Induction Program task; its sessions are on the induction endpoints. */
  induction?: boolean
  /** ONB-37: recording the company email finishes this task. */
  workEmail?: boolean
  /** ONB-40: links and videos (docs, Loom/YouTube/Fathom recordings, pages). */
  links?: TaskLink[]
}

export interface TaskLink {
  label: string
  url: string
  video: boolean
  addedBy: string | null
  addedAt: string | null
}

export interface Subtask {
  id: string
  title: string
  done: boolean
  doneBy: string | null
  doneAt: string | null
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
  /** ONB-23: the packet's name, e.g. "Priya Sharma · Java engineer · Sabre". */
  name: string | null
}

export interface Packet {
  summary: PacketSummary
  newHireEmail: string | null
  applicationId: string | null
  tasks: Task[]
  newHireFirstSeenAt: string | null
  newHireLastSeenAt: string | null
  /** ONB-17: the portal invite email. status null = packet from before invites were sent automatically. */
  invite?: PacketInvite | null
  readiness: Readiness
  newHirePhone?: string | null
  /** ONB-29: the CodeWalnut mentor. */
  mentor?: Person | null
  /** ONB-37: the company email; once set, the new hire signs in with it instead of their personal email. */
  workEmail?: { email: string; setAt: string; setBy: string | null } | null
  /** ONB-48: worked on in Onboarding Grove since then; the copy here is locked. */
  moved?: { at: string; link: string } | null
}

export interface PacketInvite {
  status: 'PENDING' | 'SENT' | 'NOT_SENT' | null
  sentAt: string | null
  sentTo: string | null
  sentBy: string | null
  problem: string | null
}

export interface CreatePacket {
  templateId: string
  applicationId?: string | null
  newHireName?: string
  newHireEmail?: string
  jobTitle?: string
  clientName?: string
  joiningDate?: string | null
  assignments?: {
    templateTaskId: string
    assigneeId: string | null
    approverId?: string | null
    fileIds?: string[]
    /** ONB-28: drop this template task from the packet. */
    leaveOut?: boolean
  }[]
  name?: string
  addOnTemplateIds?: string[]
  /** ONB-25: digits, spaces and + only. */
  newHirePhone?: string
  extraTasks?: NewTask[]
  /** ONB-35: the new hire's mentor; they are emailed. */
  mentorId?: string | null
  /** ONB-36: induction sessions from a readiness plan. */
  inductionSessions?: { title: string; description: string | null; replaces?: string | null }[]
}

/** A task added to a packet, when starting it or later (ONB-06, ONB-25). */
export interface NewTask {
  title: string
  description?: string
  category?: Category | null
  typeId?: string | null
  doneMeans?: string | null
  approvalLevel?: ApprovalLevel | null
  approverId?: string | null
  fileIds?: string[]
  assigneeId?: string | null
  dueDate?: string | null
  newHire?: boolean
  asks?: AskInput[]
  step?: string | null
  subtasks?: string[]
}

export interface UpdatePacket {
  newHireName: string
  newHireEmail?: string | null
  newHirePhone?: string | null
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
  typeId?: string
  doneMeans?: string
  step?: string
  subtasks?: string[]
  /** ONB-40: replaces the task's links. */
  links?: { label: string; url: string }[]
}

export interface MyTask {
  task: Task
  packetId: string
  newHireName: string
  jobTitle: string | null
  clientName: string | null
  joiningDate: string | null
  /** What the new hire shared for this kind of work, e.g. their bank details for payroll. */
  fromNewHire: Answer[]
  /** ONB-37: on the company email task, the address once recorded. */
  workEmail?: string | null
}

export const STATUS_LABEL: Record<TaskStatus, string> = {
  TODO: 'To do',
  IN_PROGRESS: 'In progress',
  WAITING_APPROVAL: 'Waiting for approval',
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
/** ✉️ Email owner (ONB-38): who was emailed, who wasn't and why; connectGoogle: nothing went, Gmail isn't connected. */
export interface OwnerEmailResult {
  sent: string[]
  notSent: string[]
  connectGoogle: boolean
}
export const emailOwner = (packetId: string, taskId: string) =>
  api<OwnerEmailResult>(`/onboarding/packets/${packetId}/tasks/${taskId}/email-owner`, { method: 'POST' })
export const emailOwners = (packetId: string) =>
  api<OwnerEmailResult>(`/onboarding/packets/${packetId}/email-owners`, { method: 'POST' })

/** What to tell the coordinator after ✉️ Email owner. */
export function ownerEmailNotice(r: OwnerEmailResult): string {
  if (r.connectGoogle) return 'Your Google account isn’t connected, so no email was sent. Connect Google, then try again.'
  if (r.sent.length === 0 && r.notSent.length === 0) return 'No open tasks with an owner to email.'
  return (
    (r.sent.length ? `Emailed ${r.sent.join(', ')}.` : '') + (r.notSent.length ? ` Not emailed: ${r.notSent.join('; ')}.` : '')
  ).trim()
}

export const sendInvite = (id: string) => api<Packet>(`/onboarding/packets/${id}/invite`, { method: 'POST' })
/** ONB-37: packet is null for a task owner who doesn't run onboarding. */
export const setWorkEmail = (id: string, email: string) =>
  api<{ packet: Packet | null; workEmail: string; notice: string | null }>(`/onboarding/packets/${id}/work-email`, {
    method: 'POST',
    body: JSON.stringify({ email }),
  })
/** ONB-48: a one-time code with which Onboarding Grove collects the packet. */
export interface MoveCode {
  code: string
  expiresAt: string
  /** Opens the packet in Onboarding Grove, ready to bring in; null when its address isn't known. */
  link: string | null
}
export const movePacket = (id: string) => api<MoveCode>(`/onboarding/packets/${id}/move`, { method: 'POST' })
export const reopenPacket = (id: string) => api<void>(`/onboarding/packets/${id}/move`, { method: 'DELETE' })
/** My open tasks that moved with their packet; link is null when there are none. */
export const movedTasks = () => api<{ count: number; link: string | null }>('/onboarding/moved-tasks')
export const cancelPacket = (id: string) => api<Packet>(`/onboarding/packets/${id}/cancel`, { method: 'POST' })
export const addTask = (
  packetId: string,
  input: {
    title: string
    description?: string
    category?: Category | null
    typeId?: string | null
    doneMeans?: string | null
    approvalLevel?: ApprovalLevel | null
    approverId?: string | null
    fileIds?: string[]
    assigneeId?: string | null
    dueDate?: string | null
    newHire?: boolean
    asks?: AskInput[]
    step?: string | null
    subtasks?: string[]
  },
) => api<Packet>(`/onboarding/packets/${packetId}/tasks`, { method: 'POST', body: json(input) })
/** assigneeId 'NEW_HIRE' hands the task to the new hire. */
export const assignTask = (packetId: string, taskId: string, assigneeId: string | null) =>
  api<Packet>(`/onboarding/packets/${packetId}/tasks/${taskId}/assignee`, {
    method: 'PUT',
    body: json(assigneeId === NEW_HIRE ? { newHire: true } : { assigneeId }),
  })

/** The value used in assignee pickers for "the new hire does this". */
export const NEW_HIRE = 'NEW_HIRE'

/** A file the new hire uploaded, for HR and the owner of the matching task. */
export const documentUrl = (packetId: string, documentId: string) =>
  `/api/v1/onboarding/packets/${packetId}/documents/${documentId}?inline=true`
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
  byOwner: { userId: string | null; name: string | null; email: string | null; openTasks: number; overdueTasks: number }[]
  byClient: { clientName: string | null; activePackets: number; percentComplete: number; overdueTasks: number }[]
  /** ONB-33: the Induction Program across active packets. */
  induction?: InductionStats
}

export interface InductionStats {
  hires: number
  sessions: number
  held: number
  done: number
  percentComplete: number
  quizzesPassed: number
  quizzes: number
  averageQuizScore: number | null
  exercisesAccepted: number
  exercises: number
  reviewsWaiting: number
  notScheduled: number
  people: {
    packetId: string
    newHireName: string
    clientName: string | null
    joiningDate: string | null
    sessions: number
    held: number
    done: number
    quizzesPassed: number
    quizzes: number
    exercisesAccepted: number
    exercises: number
    percent: number
    next: string
    behind: boolean
  }[]
  modules: {
    title: string
    hires: number
    done: number
    averageQuizScore: number | null
    retries: number
    sentBack: number
    reviewsWaiting: number
  }[]
}

export const getDashboard = () => api<OnboardingDashboard>('/onboarding/dashboard')

/** ONB-16: the onboarding handbook new hires' questions are answered from. */
export interface Article {
  id: string
  position: number
  title: string
  body: string
  updatedBy: string | null
  updatedAt: string
}

export const listArticles = () => api<Article[]>('/onboarding/handbook')
export const createArticle = (input: { title: string; body: string }) =>
  api<Article>('/onboarding/handbook', { method: 'POST', body: json(input) })
export const updateArticle = (id: string, input: { title: string; body: string }) =>
  api<Article>(`/onboarding/handbook/${id}`, { method: 'PUT', body: json(input) })
export const deleteArticle = (id: string) => api<void>(`/onboarding/handbook/${id}`, { method: 'DELETE' })

/** ONB-18: task types. */
export const listTypes = () => api<TaskType[]>('/onboarding/types')
export const createType = (input: SaveTaskType) => api<TaskType>('/onboarding/types', { method: 'POST', body: json(input) })
export const updateType = (id: string, input: SaveTaskType) =>
  api<TaskType>(`/onboarding/types/${id}`, { method: 'PUT', body: json(input) })

/** ONB-19: files are uploaded first, then attached to a template task or a packet task. */
export function uploadFile(file: File) {
  const body = new FormData()
  body.append('file', file)
  return api<TaskFile>('/onboarding/files', { method: 'POST', body })
}
export const attachFiles = (packetId: string, taskId: string, fileIds: string[]) =>
  api<Task>(`/onboarding/packets/${packetId}/tasks/${taskId}/files`, { method: 'POST', body: json({ fileIds }) })
export const removeFile = (packetId: string, taskId: string, fileId: string) =>
  api<Task>(`/onboarding/packets/${packetId}/tasks/${taskId}/files/${fileId}`, { method: 'DELETE' })
export const taskFileUrl = (packetId: string, taskId: string, fileId: string) =>
  `/api/v1/onboarding/packets/${packetId}/tasks/${taskId}/files/${fileId}?inline=true`
export const templateFileUrl = (templateId: string, fileId: string) =>
  `/api/v1/onboarding/templates/${templateId}/files/${fileId}?inline=true`

/** ONB-20..22: approvals and the Day-1 sign-off. */
export const getApprovals = () => api<ApprovalInbox>('/onboarding/approvals')
export const approveMany = (taskIds: string[]) =>
  api<ApprovalInbox>('/onboarding/approvals/approve-many', { method: 'POST', body: json({ taskIds }) })
export const approveTask = (packetId: string, taskId: string) =>
  api<Task>(`/onboarding/packets/${packetId}/tasks/${taskId}/approve`, { method: 'POST' })
export const sendBackTask = (packetId: string, taskId: string, reason: string) =>
  api<Task>(`/onboarding/packets/${packetId}/tasks/${taskId}/send-back`, { method: 'POST', body: json({ reason }) })
export const undoApproval = (packetId: string, taskId: string) =>
  api<Task>(`/onboarding/packets/${packetId}/tasks/${taskId}/undo-approval`, { method: 'POST' })
export const signOff = (packetId: string) => api<Packet>(`/onboarding/packets/${packetId}/sign-off`, { method: 'POST' })

/** ONB-23, ONB-24: tasks drafted from a sentence, and what earlier packets for the client needed. */
export const draftTasks = (packetId: string, text: string) =>
  api<{ tasks: DraftTask[]; ai: boolean }>(`/onboarding/packets/${packetId}/tasks/draft`, {
    method: 'POST',
    body: json({ text }),
  })
export const getSuggestions = (packetId: string) => api<Suggestion[]>(`/onboarding/packets/${packetId}/suggestions`)

export const isWaiting = (status: TaskStatus) => status === 'WAITING_APPROVAL'

/** "Approved by the AI", "Waiting for Priya", "Sent back": a short line about a task's approval. */
export function approvalLine(task: Task): string | null {
  const a = task.work?.approval
  if (!a || a.level === 'NONE') return null
  if (task.status === 'WAITING_APPROVAL') {
    return `Waiting for ${a.approver ? personLabel(a.approver) : 'an admin'} to approve`
  }
  if (task.status === 'DONE' && a.approvedByAi) return 'Approved on the AI’s checks'
  if (task.status === 'DONE' && a.approvedBy) return `Approved by ${personLabel(a.approvedBy)}`
  if (a.sentBackReason && !isFinished(task.status)) return `Sent back: ${a.sentBackReason}`
  return a.level === 'HUMAN'
    ? `${a.approver ? personLabel(a.approver) : 'An admin'} approves when done`
    : 'AI-checked when done'
}

/** ONB-27: tick one item of a task's checklist. */
export const tickSubtask = (packetId: string, taskId: string, subtaskId: string, done: boolean) =>
  api<Task>(`/onboarding/packets/${packetId}/tasks/${taskId}/subtasks/${subtaskId}`, {
    method: 'PUT',
    body: json({ done }),
  })

/** ONB-28: the areas a readiness plan can cover. */
export const PLAN_AREAS: { key: string; label: string }[] = [
  { key: 'MENTOR', label: 'A CodeWalnut mentor' },
  { key: 'AGENTIC', label: 'Agentic engineering' },
  { key: 'PR', label: 'Great pull requests' },
  { key: 'STACK', label: 'Tech stack' },
  { key: 'CULTURE', label: 'Client culture and process' },
  { key: 'STAKEHOLDERS', label: 'Stakeholder map' },
  { key: 'DOMAIN', label: 'Domain' },
  { key: 'ARCHITECTURE', label: 'Architecture' },
  { key: 'CLIENT_SITE', label: 'Day 1 at the client' },
]

export interface PlanRequest {
  clientName?: string
  project?: string
  role?: string
  techStack?: string
  clientSite?: string
  notes?: string
  focus?: string[]
}

export interface PlanTask {
  step: string | null
  title: string
  description: string | null
  typeId: string | null
  typeName: string | null
  newHire: boolean
  dueOffsetDays: number | null
  doneMeans: string | null
  subtasks: string[]
  /** ONB-36: a session of the Induction program rather than a task of its own. */
  session?: boolean
  /** The standard session it stands in for, e.g. "Tech stack training". */
  replaces?: string | null
}

/** A planned session's description: what it is, then what it covers. */
export const sessionDescription = (p: PlanTask) =>
  [p.description, ...p.subtasks.map((s) => `• ${s}`)].filter(Boolean).join('\n')

export const buildPlan = (input: PlanRequest) =>
  api<{ tasks: PlanTask[]; ai: boolean; usedKnowledge: string[] }>('/onboarding/plan', {
    method: 'POST',
    body: json(input),
  })

/** Groups items into steps, in the order each step first appears (ONB-26). */
export function groupBySteps<T>(items: T[], stepOf: (item: T) => string | null | undefined): { step: string; items: T[] }[] {
  const groups: { step: string; items: T[] }[] = []
  for (const item of items) {
    const step = stepOf(item) || 'Other'
    const group = groups.find((g) => g.step === step)
    if (group) group.items.push(item)
    else groups.push({ step, items: [item] })
  }
  return groups
}
