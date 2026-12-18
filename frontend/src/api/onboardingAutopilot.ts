import { api } from './client'

/** ONB-41: the Onboarding Autopilot. */
export interface OnboardingAutopilotRules {
  enabled: boolean
  remindBeforeDays: number
  escalateAfterDays: number
  escalateTo: string[]
  nudgeNewHire: boolean
  approvalAfterHours: number
  inductionFollowup: boolean
  day1Days: number
  notifyEmails: string[]
  /** ONB-42: remind an owner who hasn't started this many days after getting the task (0 = off). */
  followUpDays: number
}

export interface OnboardingAutopilotAction {
  id: string
  packetId: string | null
  newHireName: string | null
  kind: string
  label: string
  status: 'DONE' | 'FAILED'
  detail: string | null
  createdAt: string
}

export interface OnboardingAutopilotPanel {
  rules: OnboardingAutopilotRules
  ownerEmail: string
  account: string | null
  recent: OnboardingAutopilotAction[]
}

export const getOnboardingAutopilot = () => api<OnboardingAutopilotPanel>('/onboarding/autopilot')
export const saveOnboardingAutopilot = (rules: OnboardingAutopilotRules) =>
  api<OnboardingAutopilotPanel>('/onboarding/autopilot', { method: 'PUT', body: JSON.stringify(rules) })
export const runOnboardingAutopilot = () =>
  api<{ sent: number; failed: number; message: string }>('/onboarding/autopilot/run', { method: 'POST' })
