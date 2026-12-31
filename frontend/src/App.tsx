import { useEffect, type ReactElement } from 'react'
import { Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from './auth/AuthContext'
import { AppShell } from './components/AppShell'
import { HiringSyncProvider } from './components/HiringSync'
import { RETIRED_ROLES } from './api/types'
import { AdminUpdatesPage } from './pages/AdminUpdatesPage'
import { AuditLogPage } from './pages/AuditLogPage'
import { PlatformCompaniesPage } from './pages/PlatformCompaniesPage'
import { CandidatesPage } from './pages/CandidatesPage'
import { ClientHomePage } from './pages/ClientHomePage'
import { ClientsPage } from './pages/ClientsPage'
import { JobDetailPage } from './pages/JobDetailPage'
import { JobsPage } from './pages/JobsPage'
import { CandidateHomePage } from './pages/CandidateHomePage'
import { DetailedFeedbackPage } from './pages/DetailedFeedbackPage'
import { InterviewFeedbackPage } from './pages/InterviewFeedbackPage'
import { InterviewKitPage } from './pages/InterviewKitPage'
import { InterviewsPage } from './pages/InterviewsPage'
import { InterviewQuestionsPage } from './pages/InterviewQuestionsPage'
import { MessagesPage } from './pages/MessagesPage'
import { DashboardPage } from './pages/DashboardPage'
import { LoginPage } from './pages/LoginPage'
import { NoAccessPage } from './pages/NoAccessPage'
import { PublicJobPage, RETURN_TO_KEY } from './pages/PublicJobPage'
import { BookingPage } from './pages/BookingPage'
import { CodingRoomPage } from './pages/CodingRoomPage'
import { TakeTestPage } from './pages/TakeTestPage'
import { AskPage } from './pages/AskPage'
import { WorkflowPage } from './pages/WorkflowPage'
import { AiReviewPage } from './pages/AiReviewsPage'
import { HandsOnPage } from './pages/HandsOnPage'
import { HiringBriefPage } from './pages/HiringBriefPage'
import { CodingAssignmentsPage } from './pages/CodingAssignmentsPage'
import { TakeHomeCandidatePage } from './pages/TakeHomeCandidatePage'
import { InterviewWindowPage } from './pages/InterviewWindowPage'
import { HandsOnCandidatePage } from './pages/HandsOnCandidatePage'
import { AiInterviewsPage } from './pages/AiInterviewsPage'
import { TestsPage } from './pages/TestsPage'
import { ViewAsPage } from './pages/ViewAsPage'
import { ViewAsBanner } from './components/ViewAsBanner'
import './components/AppShell.css'
import { SettingsPage } from './pages/SettingsPage'
import { ReviewsPage } from './pages/ReviewsPage'
import { OffersPage } from './pages/OffersPage'
import { OfferPage } from './pages/OfferPage'
import { CandidatePage } from './pages/CandidatePage'
import { ChatPage } from './pages/ChatPage'
import { UsersPage } from './pages/UsersPage'
import { WhatsNewPage } from './pages/WhatsNewPage'
import { OnboardingMovedPage } from './pages/OnboardingMovedPage'

/** Screen per navigation key. The server decides which keys a user gets. */
const SCREENS: Record<string, ReactElement> = {
  dashboard: <DashboardPage />,
  ask: <AskPage />,
  workflow: <WorkflowPage />,
  jobs: <JobsPage />,
  candidates: <CandidatesPage />,
  clients: <ClientsPage />,
  interviews: <InterviewsPage />,
  'coding-assignments': <CodingAssignmentsPage />,
  'interview-questions': <InterviewQuestionsPage />,
  tests: <TestsPage />,
  'ai-interviews': <AiInterviewsPage />,
  'view-as': <ViewAsPage />,
  messages: <MessagesPage />,
  'my-reviews': <ReviewsPage />,
  offers: <OffersPage />,
  settings: <SettingsPage />,
  reports: <HiringBriefPage />,
  users: <UsersPage />,
  'audit-log': <AuditLogPage />,
  'platform-companies': <PlatformCompaniesPage />,
  'admin-updates': <AdminUpdatesPage />,
}

/** After signing in from a job link or a link in an email, go back to that page. */
function useReturnAfterSignIn(ready: boolean) {
  const navigate = useNavigate()
  useEffect(() => {
    if (!ready) return
    let target: string | null = null
    try {
      target = sessionStorage.getItem(RETURN_TO_KEY)
      sessionStorage.removeItem(RETURN_TO_KEY)
    } catch {
      target = null
    }
    if (
      target &&
      (target.startsWith('/apply/') ||
        target.startsWith('/tests/') ||
        target.startsWith('/coding/') ||
        /^\/interviews\/[^/]+\/feedback(\/details)?$/.test(target) ||
        /^\/candidates([/?]|$)/.test(target) ||
        /^\/chat\/[^/]+$/.test(target) ||
        /^\/\?chat=[\w-]+$/.test(target) ||
        /^\/offers\/[^/]+$/.test(target))
    )
      navigate(target, { replace: true })
  }, [ready, navigate])
}

/** A test link (or an interviewer's link) opened while signed out: sign in, then come back to it. */
function LoginForTest() {
  const location = useLocation()
  useEffect(() => {
    try {
      sessionStorage.setItem(RETURN_TO_KEY, location.pathname + location.search)
    } catch {
      // Storage blocked: after sign-in the candidate finds the test on their home page.
    }
  }, [location.pathname, location.search])
  return <LoginPage />
}

export function App() {
  // A candidate's booking link (PIPE-24) works for anyone, signed in or not.
  const location = useLocation()
  if (location.pathname.startsWith('/book/')) {
    return (
      <Routes>
        <Route path="/book/:token" element={<BookingPage />} />
      </Routes>
    )
  }
  // ASMT-50: a candidate's hands-on assignment link, shared on the call, works without signing in.
  if (location.pathname.startsWith('/hands-on/do/')) {
    return (
      <Routes>
        <Route path="/hands-on/do/:token" element={<HandsOnCandidatePage />} />
      </Routes>
    )
  }
  // ASMT-52: a candidate's take-home coding assignment link works without signing in.
  if (location.pathname.startsWith('/assignment/')) {
    return (
      <Routes>
        <Route path="/assignment/:token" element={<TakeHomeCandidatePage />} />
      </Routes>
    )
  }
  // PIPE-40: a candidate's link to give their interview time windows works without signing in.
  if (location.pathname.startsWith('/interview-window/')) {
    return (
      <Routes>
        <Route path="/interview-window/:token" element={<InterviewWindowPage />} />
      </Routes>
    )
  }
  // ADR-0059: onboarding links from old emails and bookmarks, for anyone, signed in or not.
  if (/^\/(onboarding|welcome)(\/|$)/.test(location.pathname)) {
    return <OnboardingMovedPage />
  }
  return (
    <>
      <ViewAsBanner />
      <HiringSyncProvider>
        <AppRoutes />
      </HiringSyncProvider>
    </>
  )
}

function AppRoutes() {
  const { state, refresh } = useAuth()
  const { search } = useLocation()
  useReturnAfterSignIn(state.status === 'candidate' || state.status === 'signed-in')

  if (state.status === 'loading') {
    return <p className="muted" style={{ padding: 24 }}>Loading…</p>
  }
  if (state.status === 'error') {
    return (
      <div style={{ padding: 24 }}>
        <p role="alert" className="alert alert-error">{state.message}</p>
        <button className="btn btn-secondary" onClick={() => void refresh()}>Try again</button>
      </div>
    )
  }
  if (state.status === 'candidate') {
    return (
      <Routes>
        <Route path="/apply/:slug" element={<PublicJobPage />} />
        <Route path="/tests/:id" element={<TakeTestPage />} />
        <Route path="/coding/:token" element={<CodingRoomPage />} />
        <Route path="*" element={<CandidateHomePage candidate={state.candidate} />} />
      </Routes>
    )
  }
  if (state.status === 'client') {
    return <ClientHomePage client={state.client} />
  }
  if (state.status === 'signed-out') {
    return (
      <Routes>
        <Route path="/apply/:slug" element={<PublicJobPage />} />
        <Route path="/tests/:id" element={<LoginForTest />} />
        <Route path="/coding/:token" element={<LoginForTest />} />
        <Route path="/interviews/:id/feedback" element={<LoginForTest />} />
        <Route path="/interviews/:id/feedback/details" element={<LoginForTest />} />
        <Route path="/offers/:id" element={<LoginForTest />} />
        <Route path="/candidates" element={<LoginForTest />} />
        <Route path="/candidates/:id" element={<LoginForTest />} />
        <Route path="/chat/:id" element={<LoginForTest />} />
        {/* MSG-27: the link to a candidate's chat. */}
        <Route path="*" element={new URLSearchParams(search).has('chat') ? <LoginForTest /> : <LoginPage />} />
      </Routes>
    )
  }

  return (
    <Routes>
      <Route path="/apply/:slug" element={<PublicJobPage />} />
      <Route path="*" element={<StaffApp />} />
    </Routes>
  )
}

function StaffApp() {
  const { state } = useAuth()
  if (state.status !== 'signed-in') return null

  const navigation = state.me.navigation
  const home = navigation[0]?.path ?? '/'
  const redirectHome = home !== '/' && !navigation.some((item) => item.key === 'dashboard')
  // Someone who only had onboarding work here is told where it is now.
  const onboardingOnly = state.me.roles.length > 0 && state.me.roles.every((role) => RETIRED_ROLES.includes(role))

  return (
    <AppShell>
      <Routes>
        {state.me.navigation
          .filter((item) => !(redirectHome && item.path === '/'))
          .map((item) => (
            <Route key={item.key} path={item.path} element={SCREENS[item.key] ?? <NoAccessPage />} />
          ))}
        {state.me.navigation.some((item) => item.key === 'jobs') && <Route path="/jobs/:id" element={<JobDetailPage />} />}
        {state.me.navigation.some((item) => item.key === 'interviews') && (
          <Route path="/interviews/:id/feedback" element={<InterviewFeedbackPage />} />
        )}
        {state.me.navigation.some((item) => item.key === 'interviews') && (
          <Route path="/interviews/:id/feedback/details" element={<DetailedFeedbackPage />} />
        )}
        {state.me.navigation.some((item) => item.key === 'interviews') && (
          <Route path="/interview-kits/:jobId" element={<InterviewKitPage />} />
        )}
        {(state.me.navigation.some((item) => item.key === 'my-reviews') ||
          state.me.capabilities.includes('VIEW_CANDIDATES') ||
          state.me.capabilities.includes('VIEW_INTERVIEWS')) && (
          <Route path="/ai-reviews/:id" element={<AiReviewPage />} />
        )}
        {(state.me.capabilities.includes('VIEW_INTERVIEWS') || state.me.capabilities.includes('MANAGE_JOBS')) && (
          <Route path="/hands-on/:id" element={<HandsOnPage />} />
        )}
        {state.me.capabilities.includes('VIEW_CANDIDATES') && <Route path="/candidates/:applicationId" element={<CandidatePage />} />}
        {/* The hiring team asks on Candidates (ASK-10); their earlier answers stay here, without a menu entry. */}
        {state.me.capabilities.includes('VIEW_CANDIDATES') && <Route path="/ask" element={<AskPage />} />}
        <Route path="/chat/:applicationId" element={<ChatPage />} />
        <Route path="/offers/:id" element={<OfferPage />} />
        {/* Links sent before the screens were merged (ADR-0050). */}
        <Route path="/ai-reviews" element={<Navigate to="/reviews" replace />} />
        <Route path="/interview-requests" element={<Navigate to="/interviews" replace />} />
        {navigation.some((item) => item.key === 'my-reviews') && (
          <Route path="/coding-assignments" element={<Navigate to="/reviews?show=coding" replace />} />
        )}
        {onboardingOnly && <Route path="/" element={<OnboardingMovedPage />} />}
        {redirectHome && <Route path="/" element={<Navigate to={home} replace />} />}
        <Route path="/whats-new" element={<WhatsNewPage />} />
        <Route path="/login" element={<Navigate to="/" replace />} />
        <Route path="*" element={<NoAccessPage />} />
      </Routes>
    </AppShell>
  )
}
