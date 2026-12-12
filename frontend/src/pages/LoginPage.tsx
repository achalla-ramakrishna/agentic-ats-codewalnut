import { useEffect, useState, type FormEvent } from 'react'
import { devLogin, getAuthConfig, GOOGLE_SIGN_IN_URL, refusalMessage } from '../api/auth'
import type { AuthConfig } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { Button, Card } from '../components/ui'
import './LoginPage.css'

/** welcome: opened from a new hire's onboarding invite (ONB-11). */
export function LoginPage({ welcome = false }: { welcome?: boolean } = {}) {
  const { refresh } = useAuth()
  const [config, setConfig] = useState<AuthConfig | null>(null)
  const [devEmail, setDevEmail] = useState('')
  const [accessCode, setAccessCode] = useState('')
  const googleFailed = new URLSearchParams(window.location.search).has('error')
  const [error, setError] = useState<string | null>(
    googleFailed
      ? 'Sign-in was refused. CodeWalnut staff: ask an Admin to add your account. Candidates: make sure your Google email is verified.'
      : null,
  )

  useEffect(() => {
    getAuthConfig()
      .then((cfg) => {
        setConfig(cfg)
        if (cfg.signInRefused) setError(refusalMessage(cfg.signInRefused))
        if (cfg.devUsers.length > 0) setDevEmail(cfg.devUsers[0].email)
      })
      .catch(() => setError('Cannot reach the ATS server.'))
  }, [])

  async function onDevLogin(event: FormEvent) {
    event.preventDefault()
    setError(null)
    try {
      await devLogin(devEmail, config?.accessCodeRequired ? accessCode : undefined)
      await refresh()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Sign-in failed')
    }
  }

  return (
    <div className="login">
      <Card>
        <div>
          <h1>{welcome ? 'Welcome aboard' : 'CodeWalnut'}</h1>
          {welcome ? (
            <p className="muted">
              Sign in with Google using the email address your invite was sent to, including a personal Gmail. Your
              onboarding steps are waiting for you.
            </p>
          ) : (
            <p className="muted">
              Candidates: continue with any Google account, including personal Gmail. CodeWalnut staff: use your
              work account.
            </p>
          )}
        </div>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        {googleFailed && config?.googleRedirectUri && (
          <p className="muted" style={{ fontSize: 12, margin: 0 }}>
            Setting up Google? The authorised redirect URI must be exactly <code>{config.googleRedirectUri}</code>
          </p>
        )}
        {config?.googleEnabled && (
          <a className="btn btn-primary" href={GOOGLE_SIGN_IN_URL}>
            Continue with Google
          </a>
        )}
        {config && !config.googleEnabled && !config.devLoginEnabled && (
          <p className="alert alert-info">Google sign-in is not configured on this server.</p>
        )}
        {config?.devLoginEnabled && (
          <form className="dev" onSubmit={onDevLogin}>
            <strong>{config.accessCodeRequired ? 'Preview login' : 'Dev login'}</strong>
            <span className="muted">
              {config.accessCodeRequired
                ? 'Shared preview with sample data — enter the access code your team shared.'
                : 'Local development only — sign in as a seeded staff user or a candidate.'}
            </span>
            <label className="field">
              User
              <select className="input" value={devEmail} onChange={(e) => setDevEmail(e.target.value)}>
                {config.devUsers.map((u) => (
                  <option key={u.email} value={u.email}>
                    {u.email} — {u.label}
                  </option>
                ))}
              </select>
            </label>
            {config.accessCodeRequired && (
              <label className="field">
                Access code
                <input
                  className="input"
                  type="password"
                  autoComplete="off"
                  value={accessCode}
                  onChange={(e) => setAccessCode(e.target.value)}
                />
              </label>
            )}
            <Button type="submit" variant="secondary" disabled={!devEmail || (config.accessCodeRequired && !accessCode)}>
              Sign in as this user
            </Button>
          </form>
        )}
      </Card>
    </div>
  )
}
