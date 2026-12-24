import type { NavItem } from './api/types'

/**
 * The two places a person works in (ADR-0038). Someone with access to both picks one after signing in and only
 * sees that one's screens; Admin screens sit below either.
 */
export type Workspace = 'HIRING' | 'ONBOARDING'

export const WORKSPACES: Record<Workspace, { name: string; tagline: string; points: string[] }> = {
  HIRING: {
    name: 'ATS Grove',
    tagline: 'Find and hire the right people.',
    points: ['Openings and candidates', 'AI interviews and tests', 'Offers'],
  },
  ONBOARDING: {
    name: 'Onboarding Grove',
    tagline: 'Get every new hire ready for Day 1.',
    points: ['Onboarding packets and tasks', 'New hires and their documents', 'Who is ready, who is at risk'],
  },
}

const ORDER: Workspace[] = ['HIRING', 'ONBOARDING']
const STORAGE_KEY = 'grove.workspace'

/** Workspaces this person has at least one screen in. */
export function workspacesOf(navigation: NavItem[]): Workspace[] {
  return ORDER.filter((workspace) => navigation.some((item) => item.module === workspace))
}

const HIRING_DETAIL_PATHS = ['/jobs/', '/candidates/', '/interviews/', '/interview-kits/', '/ai-reviews/', '/hands-on/']

/** The workspace a screen belongs to, or null for shared screens (Admin, What's new) and the home page. */
export function workspaceOfPath(pathname: string, navigation: NavItem[]): Workspace | null {
  if (pathname === '/' || pathname === '') return null
  if (pathname === '/onboarding' || pathname.startsWith('/onboarding/')) return 'ONBOARDING'
  if (HIRING_DETAIL_PATHS.some((prefix) => pathname.startsWith(prefix))) return 'HIRING'
  const item = navigation.find((n) => n.path !== '/' && (pathname === n.path || pathname.startsWith(`${n.path}/`)))
  return item?.module === 'HIRING' || item?.module === 'ONBOARDING' ? item.module : null
}

/** The first screen of a workspace. */
export function homeOf(workspace: Workspace, navigation: NavItem[]): string {
  return navigation.find((item) => item.module === workspace)?.path ?? '/'
}

export function storedWorkspace(): Workspace | null {
  try {
    const value = window.sessionStorage.getItem(STORAGE_KEY)
    return value === 'HIRING' || value === 'ONBOARDING' ? value : null
  } catch {
    return null
  }
}

export function rememberWorkspace(workspace: Workspace | null) {
  try {
    if (workspace) window.sessionStorage.setItem(STORAGE_KEY, workspace)
    else window.sessionStorage.removeItem(STORAGE_KEY)
  } catch {
    // Private mode: the choice just isn't remembered across reloads.
  }
}
