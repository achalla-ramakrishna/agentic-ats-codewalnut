import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react'
import { createUser, listUsers, updateUser } from '../api/users'
import { RETIRED_ROLES, ROLE_GROUPS, ROLE_LABELS, type Role, type User } from '../api/types'
import { useMe } from '../auth/AuthContext'
import { Badge, Button, Card, PageHeader } from '../components/ui'

function RolePicker({ value, onChange, idPrefix }: { value: Role[]; onChange: (roles: Role[]) => void; idPrefix: string }) {
  // Onboarding roles are given in Onboarding Grove; whoever still has one here can have it taken away (ADR-0059).
  const [retired] = useState(() => value.filter((r) => RETIRED_ROLES.includes(r)))
  const groups = retired.length > 0 ? [...ROLE_GROUPS, { label: 'Onboarding (not used here)', roles: retired }] : ROLE_GROUPS
  return (
    <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0, gap: 6 }}>
      <legend className="visually-hidden">Roles</legend>
      {groups.map((group) => (
        <div key={group.label} className="row" style={{ flexWrap: 'wrap', gap: 12 }} role="group" aria-label={group.label}>
          <span className="muted" style={{ minWidth: 150, fontSize: '0.85rem' }}>
            {group.label}
          </span>
          {group.roles.map((role) => {
            const id = `${idPrefix}-${role}`
            return (
              <label key={role} htmlFor={id} className="row" style={{ gap: 4 }}>
                <input
                  id={id}
                  type="checkbox"
                  checked={value.includes(role)}
                  onChange={(e) => onChange(e.target.checked ? [...value, role] : value.filter((r) => r !== role))}
                />
                {ROLE_LABELS[role]}
              </label>
            )
          })}
        </div>
      ))}
    </fieldset>
  )
}

function NewUserForm({ onCreated }: { onCreated: () => void }) {
  const [email, setEmail] = useState('')
  const [name, setName] = useState('')
  const [roles, setRoles] = useState<Role[]>([])
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    setSaving(true)
    try {
      await createUser({ email, name: name || undefined, roles })
      setEmail('')
      setName('')
      setRoles([])
      onCreated()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not create user')
    } finally {
      setSaving(false)
    }
  }

  return (
    <Card>
      <form className="stack" onSubmit={onSubmit} aria-label="Add user">
        <h2>Add a user</h2>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        <div className="row" style={{ alignItems: 'flex-end' }}>
          <label className="field">
            Email
            <input className="input" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
          </label>
          <label className="field">
            Name
            <input className="input" value={name} onChange={(e) => setName(e.target.value)} />
          </label>
        </div>
        <RolePicker value={roles} onChange={setRoles} idPrefix="new" />
        <p className="muted" style={{ margin: 0 }}>
          Addresses outside your company (e.g. Gmail, a vendor's domain) can only be reviewers; they sign in
          with Google. Onboarding has its own app, Onboarding Grove, with its own users.
        </p>
        <div className="row" style={{ gap: 8, alignItems: 'center' }}>
          <Button type="submit" disabled={saving || roles.length === 0 || !email}>
            Add user
          </Button>
          {email && roles.length === 0 && <span className="muted">Tick at least one role to add them.</span>}
        </div>
      </form>
    </Card>
  )
}

function UserRow({ user, isSelf, onChanged }: { user: User; isSelf: boolean; onChanged: () => void }) {
  const [editing, setEditing] = useState(false)
  const [roles, setRoles] = useState<Role[]>(user.roles)
  const [copies, setCopies] = useState(user.interviewCopies ?? false)
  const [error, setError] = useState<string | null>(null)

  async function save(patch: { roles?: Role[]; active?: boolean; interviewCopies?: boolean }) {
    setError(null)
    try {
      await updateUser(user.id, patch)
      setEditing(false)
      onChanged()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Update failed')
    }
  }

  return (
    <tr>
      <td>
        <div>{user.name ?? '—'}</div>
        <div className="muted">{user.email}</div>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
      </td>
      <td>
        {editing ? (
          <div className="stack" style={{ gap: 10 }}>
            <RolePicker value={roles} onChange={setRoles} idPrefix={user.id} />
            <label className="row" style={{ gap: 4 }}>
              <input type="checkbox" checked={copies} onChange={(e) => setCopies(e.target.checked)} />
              Copy them on every email to interviewers
            </label>
          </div>
        ) : (
          <div className="row">
            {user.roles.map((role) => (
              <Badge key={role} tone="primary">
                {ROLE_LABELS[role]}
              </Badge>
            ))}
            {user.interviewCopies && <Badge>Copied on interviewers’ emails</Badge>}
          </div>
        )}
      </td>
      <td>{user.active ? <Badge>Active</Badge> : <Badge tone="danger">Deactivated</Badge>}</td>
      <td className="muted">{user.lastLoginAt ? new Date(user.lastLoginAt).toLocaleString() : 'Never'}</td>
      <td>
        <div className="row">
          {editing ? (
            <>
              <Button size="sm" disabled={roles.length === 0} onClick={() => void save(copies === (user.interviewCopies ?? false) ? { roles } : { roles, interviewCopies: copies })}>
                Save
              </Button>
              <Button size="sm" variant="ghost" onClick={() => { setRoles(user.roles); setCopies(user.interviewCopies ?? false); setEditing(false) }}>
                Cancel
              </Button>
            </>
          ) : (
            <Button size="sm" variant="secondary" onClick={() => setEditing(true)}>
              Edit
            </Button>
          )}
          {!isSelf && (
            <Button size="sm" variant="ghost" onClick={() => void save({ active: !user.active })}>
              {user.active ? 'Deactivate' : 'Reactivate'}
            </Button>
          )}
        </div>
      </td>
    </tr>
  )
}

/** How many users one page shows. */
export const USERS_PER_PAGE = 20

/** A user matches when every word of the search is in their name, email or a role's name. */
export function matchesUser(user: User, query: string): boolean {
  const hay = [user.name ?? '', user.email, ...user.roles.map((r) => ROLE_LABELS[r])].join(' ').toLowerCase()
  return query
    .toLowerCase()
    .split(/\s+/)
    .filter(Boolean)
    .every((word) => hay.includes(word))
}

export function UsersPage() {
  const me = useMe()
  const [users, setUsers] = useState<User[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [query, setQuery] = useState('')
  const [role, setRole] = useState<Role | ''>('')
  const [status, setStatus] = useState<'all' | 'active' | 'inactive'>('all')
  const [page, setPage] = useState(0)

  const filtered = useMemo(
    () =>
      (users ?? []).filter(
        (u) =>
          matchesUser(u, query) &&
          (!role || u.roles.includes(role)) &&
          (status === 'all' || (status === 'active') === u.active),
      ),
    [users, query, role, status],
  )
  const pages = Math.max(1, Math.ceil(filtered.length / USERS_PER_PAGE))
  const current = Math.min(page, pages - 1)
  const shown = filtered.slice(current * USERS_PER_PAGE, (current + 1) * USERS_PER_PAGE)

  const load = useCallback(() => {
    listUsers()
      .then(setUsers)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load users'))
  }, [])

  useEffect(load, [load])

  return (
    <div className="stack">
      <PageHeader title="Users" description="Only people listed here can sign in. Changes apply on their next click." />
      <NewUserForm onCreated={load} />
      <Card>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        {!users && !error && <p className="muted">Loading…</p>}
        {users && (
          <div className="row" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'flex-end', marginBottom: 8 }}>
            <label className="field" style={{ flex: '1 1 220px', minWidth: 0 }}>
              Search
              <input
                className="input"
                type="search"
                aria-label="Search users"
                placeholder="Name, email or role"
                value={query}
                onChange={(e) => {
                  setQuery(e.target.value)
                  setPage(0)
                }}
              />
            </label>
            <label className="field">
              Role
              <select
                className="input"
                aria-label="Filter by role"
                value={role}
                onChange={(e) => {
                  setRole(e.target.value as Role | '')
                  setPage(0)
                }}
              >
                <option value="">Any role</option>
                {(Object.keys(ROLE_LABELS) as Role[]).filter((r) => !RETIRED_ROLES.includes(r) || users.some((u) => u.roles.includes(r))).map((r) => (
                  <option key={r} value={r}>
                    {ROLE_LABELS[r]}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              Status
              <select
                className="input"
                aria-label="Filter by status"
                value={status}
                onChange={(e) => {
                  setStatus(e.target.value as 'all' | 'active' | 'inactive')
                  setPage(0)
                }}
              >
                <option value="all">Everyone</option>
                <option value="active">Active</option>
                <option value="inactive">Deactivated</option>
              </select>
            </label>
          </div>
        )}
        {users && filtered.length === 0 && <p className="muted">No users match.</p>}
        {users && filtered.length > 0 && (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>User</th>
                  <th>Roles</th>
                  <th>Status</th>
                  <th>Last sign-in</th>
                  <th>
                    <span className="visually-hidden">Actions</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {shown.map((user) => (
                  <UserRow key={user.id} user={user} isSelf={user.id === me.id} onChanged={load} />
                ))}
              </tbody>
            </table>
          </div>
        )}
        {users && filtered.length > 0 && (
          <nav className="row" aria-label="Pages of users" style={{ gap: 8, alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', marginTop: 8 }}>
            <span className="muted">
              Showing {current * USERS_PER_PAGE + 1}–{current * USERS_PER_PAGE + shown.length} of {filtered.length}
              {filtered.length !== users.length ? ` (of ${users.length} users)` : ''}
            </span>
            {pages > 1 && (
              <span className="row" style={{ gap: 6, alignItems: 'center' }}>
                <Button size="sm" variant="ghost" disabled={current === 0} onClick={() => setPage(current - 1)}>
                  ← Previous
                </Button>
                <span>
                  Page {current + 1} of {pages}
                </span>
                <Button size="sm" variant="ghost" disabled={current >= pages - 1} onClick={() => setPage(current + 1)}>
                  Next →
                </Button>
              </span>
            )}
          </nav>
        )}
      </Card>
    </div>
  )
}
