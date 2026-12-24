import { Link } from 'react-router-dom'
import type { NavItem } from '../api/types'

/** Screens opened from Home or Settings get a way back instead of a row of tabs: both list their screens themselves. */
const BACK_ONLY = ['dashboard', 'settings']

/** The screen a path belongs to: the longest matching path, so /onboarding/dashboard isn't /onboarding. */
export function screenAt(pathname: string, navigation: NavItem[]): NavItem | undefined {
  return navigation
    .filter((n) => (n.path === '/' ? pathname === '/' : pathname === n.path || pathname.startsWith(`${n.path}/`)))
    .sort((a, b) => b.path.length - a.path.length)[0]
}

/** The menu entry to highlight: the screen itself, or the one it is opened from (ADR-0050). */
export function menuEntryAt(pathname: string, navigation: NavItem[]): NavItem | undefined {
  const here = screenAt(pathname, navigation)
  return (here?.parent && navigation.find((n) => n.key === here.parent)) || here
}

/** ADR-0050: the screens that share a menu entry, as tabs above each of them; the menu itself stays short. */
export function SubNav({ pathname, navigation, counts = {} }: { pathname: string; navigation: NavItem[]; counts?: Record<string, number> }) {
  const here = navigation.find((n) => n.path === pathname)
  if (!here) return null
  const top = here.parent ? navigation.find((n) => n.key === here.parent) : here
  if (!top) return null
  if (BACK_ONLY.includes(top.key)) {
    return top === here ? null : (
      <p className="subnav-back">
        <Link to={top.path}>← {top.label}</Link>
      </p>
    )
  }
  const tabs = [top, ...navigation.filter((n) => n.parent === top.key)]
  if (tabs.length < 2) return null
  return (
    <nav className="subnav" aria-label={top.label}>
      {tabs.map((t) => (
        <Link key={t.key} to={t.path} aria-current={t === here ? 'page' : undefined} className={t === here ? 'active' : undefined}>
          {t.label}
          {!!counts[t.key] && (
            <span className="nav-count" aria-label={`${counts[t.key]} new`}>
              {counts[t.key]}
            </span>
          )}
        </Link>
      ))}
    </nav>
  )
}
