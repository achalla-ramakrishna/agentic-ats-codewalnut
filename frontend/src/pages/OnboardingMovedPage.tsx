import { useLocation } from 'react-router-dom'
import { useOnboardingUrl } from '../components/useOnboardingUrl'
import { Card } from '../components/ui'
import './LoginPage.css'

/** AUTH-24 (ADR-0059): onboarding has its own app. A link from an old email or bookmark leads to the same page there. */
export function OnboardingMovedPage() {
  const { pathname, search } = useLocation()
  const url = useOnboardingUrl()
  const page = pathname === '/' ? '' : pathname + search
  return (
    <div className="login">
      <Card>
        <div>
          <h1>Onboarding has its own app now</h1>
          <p className="muted">It is called Onboarding Grove. Sign in there with the same Google account you used here.</p>
        </div>
        {url && (
          <a className="btn btn-primary" href={url + page}>
            Open Onboarding Grove
          </a>
        )}
        {url === null && <p className="alert alert-info">Ask your HR contact for the link.</p>}
      </Card>
    </div>
  )
}
