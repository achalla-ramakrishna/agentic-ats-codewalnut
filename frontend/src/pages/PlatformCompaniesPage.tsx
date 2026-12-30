import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { createCompany, listCompanies, slugFor, updateCompany, type CompanyView } from '../api/companies'
import { PRODUCT_MODULE_LABELS, type ProductModule } from '../api/types'
import { useAuth, useMe } from '../auth/AuthContext'
import { Badge, Button, Card, PageHeader } from '../components/ui'

/** What a company can have here; onboarding is its own app (ADR-0059). */
const MODULES: ProductModule[] = ['HIRE']

function domainList(text: string): string[] {
  return text
    .split(/[\s,]+/)
    .map((d) => d.trim())
    .filter(Boolean)
}

function NewCompanyForm({ onCreated }: { onCreated: () => void }) {
  const [name, setName] = useState('')
  const [slug, setSlug] = useState('')
  const [slugTouched, setSlugTouched] = useState(false)
  const [modules, setModules] = useState<ProductModule[]>(['HIRE'])
  const [domains, setDomains] = useState('')
  const [adminEmail, setAdminEmail] = useState('')
  const [adminName, setAdminName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  // Fill what we can work out (UX rule 2): the short name from the name, the domain from the admin's email.
  const shownSlug = slugTouched ? slug : slugFor(name)
  const emailDomain = adminEmail.includes('@') ? adminEmail.split('@')[1] : ''

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    setSaving(true)
    try {
      const list = domainList(domains)
      await createCompany({
        name,
        slug: shownSlug,
        modules,
        domains: list.length > 0 ? list : emailDomain && !/gmail\.com$/i.test(emailDomain) ? [emailDomain] : [],
        adminEmail,
        adminName: adminName || undefined,
      })
      setName('')
      setSlug('')
      setSlugTouched(false)
      setDomains('')
      setAdminEmail('')
      setAdminName('')
      onCreated()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not create the company')
    } finally {
      setSaving(false)
    }
  }

  return (
    <Card>
      <form className="stack" onSubmit={onSubmit} aria-label="Add a company">
        <h2>Add a company</h2>
        <p className="muted">
          The company gets its own data, users and roles. Its first admin signs in with Google and adds everyone else.
        </p>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        <div className="row" style={{ alignItems: 'flex-end', flexWrap: 'wrap' }}>
          <label className="field">
            Company name
            <input className="input" required value={name} onChange={(e) => setName(e.target.value)} />
          </label>
          <label className="field">
            Short name
            <input
              className="input"
              required
              value={shownSlug}
              onChange={(e) => {
                setSlugTouched(true)
                setSlug(e.target.value)
              }}
            />
          </label>
        </div>
        <div className="row" style={{ alignItems: 'flex-end', flexWrap: 'wrap' }}>
          <label className="field">
            First admin&apos;s email
            <input className="input" type="email" required value={adminEmail} onChange={(e) => setAdminEmail(e.target.value)} />
          </label>
          <label className="field">
            First admin&apos;s name
            <input className="input" value={adminName} onChange={(e) => setAdminName(e.target.value)} />
          </label>
          <label className="field">
            Google domains
            <input
              className="input"
              placeholder={emailDomain && !/gmail\.com$/i.test(emailDomain) ? emailDomain : 'example.com'}
              value={domains}
              onChange={(e) => setDomains(e.target.value)}
            />
          </label>
        </div>
        <fieldset className="row" style={{ border: 0, padding: 0, margin: 0 }}>
          <legend className="muted" style={{ fontSize: '0.85rem' }}>
            Modules
          </legend>
          {MODULES.map((m) => (
            <label key={m} className="row" style={{ gap: 4 }}>
              <input
                type="checkbox"
                checked={modules.includes(m)}
                onChange={(e) => setModules(e.target.checked ? [...modules, m] : modules.filter((x) => x !== m))}
              />
              {PRODUCT_MODULE_LABELS[m]}
            </label>
          ))}
        </fieldset>
        <div>
          <Button type="submit" disabled={saving || !name || !shownSlug || !adminEmail}>
            Add company
          </Button>
        </div>
      </form>
    </Card>
  )
}

function CompanyRow({ company, isCurrent, onChanged }: { company: CompanyView; isCurrent: boolean; onChanged: () => void }) {
  const [error, setError] = useState<string | null>(null)
  const [editingDomains, setEditingDomains] = useState(false)
  const [domains, setDomains] = useState(company.domains.join(', '))

  async function save(patch: Parameters<typeof updateCompany>[1]) {
    setError(null)
    try {
      await updateCompany(company.id, patch)
      setEditingDomains(false)
      onChanged()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Update failed')
    }
  }

  const suspended = company.status === 'SUSPENDED'
  return (
    <tr>
      <td>
        <div>
          {company.name} {isCurrent && <Badge tone="primary">You are here</Badge>}
        </div>
        <div className="muted">{company.slug}</div>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
      </td>
      <td>
        <div className="row" role="group" aria-label={`Modules of ${company.name}`}>
          {MODULES.map((m) => (
            <label key={m} className="row" style={{ gap: 4 }}>
              <input
                type="checkbox"
                checked={company.modules.includes(m)}
                onChange={(e) =>
                  void save({ modules: e.target.checked ? [...company.modules, m] : company.modules.filter((x) => x !== m) })
                }
              />
              {PRODUCT_MODULE_LABELS[m]}
            </label>
          ))}
        </div>
      </td>
      <td>
        {editingDomains ? (
          <div className="row">
            <input
              className="input"
              aria-label={`Google domains of ${company.name}`}
              value={domains}
              onChange={(e) => setDomains(e.target.value)}
            />
            <Button size="sm" onClick={() => void save({ domains: domainList(domains) })}>
              Save
            </Button>
          </div>
        ) : (
          <Button size="sm" variant="ghost" onClick={() => setEditingDomains(true)}>
            {company.domains.length > 0 ? company.domains.join(', ') : 'Add a domain'}
          </Button>
        )}
      </td>
      <td>{company.activeMembers}</td>
      <td>{suspended ? <Badge tone="danger">Suspended</Badge> : <Badge>Active</Badge>}</td>
      <td>
        {!isCurrent && (
          <Button size="sm" variant="secondary" onClick={() => void save({ status: suspended ? 'ACTIVE' : 'SUSPENDED' })}>
            {suspended ? 'Reactivate' : 'Suspend'}
          </Button>
        )}
      </td>
    </tr>
  )
}

/** The platform console (ADR-0034): every company on the platform, its modules and Google domains. */
export function PlatformCompaniesPage() {
  const me = useMe()
  const { refresh } = useAuth()
  const [companies, setCompanies] = useState<CompanyView[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    listCompanies()
      .then(setCompanies)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load companies'))
  }, [])

  useEffect(() => load(), [load])

  const changed = () => {
    load()
    void refresh()
  }

  return (
    <div className="stack">
      <PageHeader
        title="Companies"
        description="Every company on the platform. Switch modules on or off and the company's people see the change on their next click."
      />
      <NewCompanyForm onCreated={changed} />
      <Card>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        {!companies && !error && <p className="muted">Loading…</p>}
        {companies && (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Company</th>
                  <th>Modules</th>
                  <th>Google domains</th>
                  <th>Active users</th>
                  <th>Status</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {companies.map((c) => (
                  <CompanyRow key={c.id} company={c} isCurrent={c.id === me.company?.id} onChanged={changed} />
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </div>
  )
}
