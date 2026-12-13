import type { ReactNode } from 'react'
import { NavLink, useLocation } from 'react-router-dom'
import { useAuth, useMe } from '../auth/AuthContext'
import { ROLE_LABELS, type NavItem } from '../api/types'
import { WORKSPACES, type Workspace } from '../workspaces'
import { CompanySwitcher } from './CompanySwitcher'
import { Badge, Button } from './ui'
import { useNewResults } from './useNewResults'
import { useWhatsNew } from './useWhatsNew'
import './AppShell.css'

/** Shorter labels inside Onboarding Grove, where "Onboarding" is already the context. */
const SHORT_LABELS: Record<string, string> = {
  'onboarding-dashboard': 'Dashboard',
  onboarding: 'Packets',
  'my-onboarding-tasks': 'My tasks',
  'my-new-hires': 'My new hires',
  'onboarding-approvals': 'Approvals',
  'onboarding-templates': 'Templates',
  'onboarding-types': 'Task types',
  'onboarding-handbook': 'Handbook',
}

/**
 * Layout for signed-in users. Navigation comes from the server (GET /me); only the chosen workspace's screens are
 * shown, with Admin screens below (ADR-0038).
 */
export function AppShell({
  children,
  workspace = null,
  workspaces = [],
  onSwitch,
}: {
  children: ReactNode
  workspace?: Workspace | null
  workspaces?: Workspace[]
  onSwitch?: (workspace: Workspace) => void
}) {
  const me = useMe()
  const { signOut } = useAuth()
  const { unseen } = useWhatsNew()
  const { results: newResults } = useNewResults(me.capabilities.includes('MANAGE_JOBS') && me.navigation.some((n) => n.key === 'tests'))

  const { pathname } = useLocation()
  const navPaths = me.navigation.map((item) => item.path)
  const isAdmin = (item: NavItem) => item.module === 'ADMIN' || item.module === 'PLATFORM'
  const main = me.navigation.filter((item) => !isAdmin(item) && (!workspace || !item.module || item.module === workspace))
  const admin = me.navigation.filter(isAdmin)
  const other = workspaces.find((w) => w !== workspace)

  function link(item: NavItem) {
    const label = workspace === 'ONBOARDING' ? (SHORT_LABELS[item.key] ?? item.label) : item.label
    return (
      <NavLink
        key={item.key}
        to={item.path}
        end={item.path === '/'}
        className={({ isActive }) => {
          // A parent like /onboarding is not active on a sibling screen that has its own link (/onboarding/dashboard).
          const onSibling = navPaths.some((p) => p !== item.path && p.startsWith(`${item.path}/`) && pathname.startsWith(p))
          return [item.key === 'tests' ? 'nav-with-count' : '', isActive && !onSibling ? 'active' : ''].filter(Boolean).join(' ') || undefined
        }}
      >
        {label}
        {item.key === 'tests' && newResults.length > 0 && (
          <span className="nav-count" aria-label={`${newResults.length} new test result${newResults.length === 1 ? '' : 's'}`}>
            {newResults.length}
          </span>
        )}
      </NavLink>
    )
  }

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">
          <img src="/favicon.svg" alt="" />
          <span>{workspace ? WORKSPACES[workspace].name : 'Grove'}</span>
        </div>
        <CompanySwitcher />
        {other && workspace && onSwitch && (
          <button type="button" className="workspace-switch" onClick={() => onSwitch(other)}>
            Switch to {WORKSPACES[other].name}
          </button>
        )}
        <nav className="nav" aria-label="Main">
          {main.map(link)}
          {admin.length > 0 && main.length > 0 && <span className="nav-section">Admin</span>}
          {admin.map(link)}
          <NavLink to="/whats-new" className="nav-whats-new">
            What&apos;s new
            {unseen.length > 0 && (
              <span className="nav-count" aria-label={`${unseen.length} new`}>
                {unseen.length}
              </span>
            )}
          </NavLink>
        </nav>
        <div className="sidebar-footer">
          <span className="who">{me.name ?? me.email}</span>
          <div className="row">
            {me.roles.map((role) => (
              <Badge key={role} tone="primary">
                {ROLE_LABELS[role]}
              </Badge>
            ))}
          </div>
          <Button variant="secondary" size="sm" onClick={() => void signOut()}>
            Sign out
          </Button>
        </div>
      </aside>
      <main className="main">
        <div className="main-inner">{children}</div>
      </main>
    </div>
  )
}
