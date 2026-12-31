import type { ReactNode } from 'react'
import { Link, NavLink, useLocation } from 'react-router-dom'
import { useAuth, useMe } from '../auth/AuthContext'
import { ROLE_LABELS, type NavItem } from '../api/types'
import { CompanySwitcher } from './CompanySwitcher'
import { ScoutProvider } from './Scout'
import { SubNav, menuEntryAt } from './SubNav'
import { Badge, Button } from './ui'
import { useNewResults } from './useNewResults'
import { useWhatsNew } from './useWhatsNew'
import './AppShell.css'

/**
 * Layout for signed-in users. Navigation comes from the server (GET /me), with Admin screens below. Screens opened from
 * another one are its tabs, not menu entries (ADR-0050).
 */
export function AppShell({ children }: { children: ReactNode }) {
  const me = useMe()
  const { signOut } = useAuth()
  const { unseen } = useWhatsNew()
  const { results: newResults } = useNewResults(me.capabilities.includes('MANAGE_JOBS') && me.navigation.some((n) => n.key === 'tests'))

  const { pathname } = useLocation()
  const current = menuEntryAt(pathname, me.navigation)
  const isAdmin = (item: NavItem) => item.module === 'ADMIN' || item.module === 'PLATFORM'
  const menu = me.navigation.filter((item) => !item.parent)
  const main = menu.filter((item) => !isAdmin(item))
  const admin = menu.filter(isAdmin)

  function link(item: NavItem) {
    return (
      <Link key={item.key} to={item.path} className={item === current ? 'active' : undefined} aria-current={item === current ? 'page' : undefined}>
        {item.label}
      </Link>
    )
  }

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">
          <img src="/favicon.svg" alt="" />
          <span>ATS Grove</span>
        </div>
        <CompanySwitcher />
        <nav className="nav" aria-label="Main">
          {main.map(link)}
          {admin.length > 1 && main.length > 0 && <span className="nav-section">Admin</span>}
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
      <main className="main with-scout">
        <div className="main-inner">
          <SubNav pathname={pathname} navigation={me.navigation} counts={{ tests: newResults.length }} />
          <ScoutProvider>{children}</ScoutProvider>
        </div>
      </main>
    </div>
  )
}
