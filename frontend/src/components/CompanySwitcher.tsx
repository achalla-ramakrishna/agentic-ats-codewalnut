import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { switchCompany } from '../api/companies'
import { useAuth, useMe } from '../auth/AuthContext'

/**
 * The company this person is working in (ADR-0034). Someone in more than one company switches here; everything
 * on screen then belongs to the chosen company.
 */
export function CompanySwitcher() {
  const me = useMe()
  const { refresh } = useAuth()
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)
  const companies = me.companies ?? []

  if (!me.company && companies.length === 0) {
    return null
  }
  if (companies.length <= 1) {
    return <div className="company-name">{me.company?.name}</div>
  }

  async function choose(companyId: string) {
    setError(null)
    try {
      await switchCompany(companyId)
      await refresh()
      navigate('/')
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not switch company')
    }
  }

  return (
    <div className="company-switcher">
      <label className="visually-hidden" htmlFor="company-switcher">
        Company
      </label>
      <select
        id="company-switcher"
        className="input"
        value={me.company?.id ?? ''}
        onChange={(e) => void choose(e.target.value)}
      >
        {!me.company && <option value="">Choose a company</option>}
        {companies.map((c) => (
          <option key={c.id} value={c.id}>
            {c.name}
          </option>
        ))}
      </select>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
    </div>
  )
}
