import { useAuth, useMe } from '../auth/AuthContext'
import { WORKSPACES, type Workspace } from '../workspaces'
import './ModuleChooser.css'

/** Shown after sign-in to someone who can work in both ATS Grove and Onboarding Grove (ADR-0038). */
export function ModuleChooser({ workspaces, onChoose }: { workspaces: Workspace[]; onChoose: (workspace: Workspace) => void }) {
  const me = useMe()
  const { signOut } = useAuth()
  const firstName = (me.name ?? me.email).split(/[\s@]/)[0]

  return (
    <main className="chooser">
      <div className="chooser-inner">
        <header className="chooser-head">
          <img src="/favicon.svg" alt="" />
          <span className="chooser-product">Grove</span>
          {me.company && <span className="chooser-company">{me.company.name}</span>}
        </header>
        <h1>Hi {firstName}, where do you want to work?</h1>
        <div className="chooser-cards">
          {workspaces.map((workspace, index) => {
            const info = WORKSPACES[workspace]
            return (
              <button
                key={workspace}
                type="button"
                className={`chooser-card chooser-card-${workspace.toLowerCase()}`}
                onClick={() => onChoose(workspace)}
                autoFocus={index === 0}
              >
                <span className="chooser-name">{info.name}</span>
                <span className="chooser-tagline">{info.tagline}</span>
                <ul>
                  {info.points.map((point) => (
                    <li key={point}>{point}</li>
                  ))}
                </ul>
                <span className="chooser-open" aria-hidden="true">
                  Open →
                </span>
              </button>
            )
          })}
        </div>
        <p className="chooser-foot">
          You can switch any time from the top of the sidebar.{' '}
          <button type="button" className="chooser-link" onClick={() => void signOut()}>
            Sign out
          </button>
        </p>
      </div>
    </main>
  )
}
