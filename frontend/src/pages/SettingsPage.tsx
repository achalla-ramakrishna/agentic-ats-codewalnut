import { Link } from 'react-router-dom'
import type { NavItem } from '../api/types'
import { useMe } from '../auth/AuthContext'
import { Card, PageHeader } from '../components/ui'

const GROUPS: { title: string; keys: string[] }[] = [
  { title: 'People and roles', keys: ['users', 'view-as'] },
  { title: 'Hiring', keys: ['tests'] },
  { title: 'Records', keys: ['admin-updates', 'audit-log', 'platform-companies'] },
]

const ABOUT: Record<string, string> = {
  users: 'Add people, choose their roles, and turn off accounts nobody uses.',
  'view-as': 'See the app exactly as a colleague, candidate or client sees it.',
  tests: 'The tests, AI interviews and question banks used for openings.',
  'admin-updates': 'The hiring emails admins get, and who gets them.',
  'audit-log': 'Who did what, and when.',
  'platform-companies': 'The companies on this platform and what each one uses.',
}

/** ADM-18: everything an admin sets up, on one page, so it stays out of the daily menu. */
export function SettingsPage() {
  const { navigation } = useMe()
  const mine = navigation.filter((n) => n.parent === 'settings')
  const groups = GROUPS.map((g) => ({ ...g, items: g.keys.map((k) => mine.find((n) => n.key === k)).filter((n): n is NavItem => !!n) }))
  return (
    <div className="stack">
      <PageHeader title="Settings" description="People, tests and records. Rules for one opening are on that opening’s Settings tab." />
      {groups
        .filter((g) => g.items.length > 0)
        .map((g) => (
          <Card key={g.title}>
            <h2 className="settings-group">{g.title}</h2>
            <ul className="settings-list">
              {g.items.map((n) => (
                <li key={n.key}>
                  <Link to={n.path}>{n.label}</Link>
                  <span className="muted">{ABOUT[n.key]}</span>
                </li>
              ))}
            </ul>
          </Card>
        ))}
    </div>
  )
}
