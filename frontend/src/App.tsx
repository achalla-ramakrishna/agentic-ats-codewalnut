import { useEffect, useState, type ReactElement } from 'react'
import { Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from './auth/AuthContext'
import { AppShell } from './components/AppShell'
import { HiringSyncProvider } from './components/HiringSync'
import { ModuleChooser } from './components/ModuleChooser'
import { homeOf, rememberWorkspace, storedWorkspace, workspaceOfPath, workspacesOf, type Workspace } from './workspaces'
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
import { UsersPage } from './pages/UsersPage'
import { WhatsNewPage } from './pages/WhatsNewPage'
import { OnboardingDashboardPage } from './pages/OnboardingDashboardPage'
import { OnboardingHandbookPage } from './pages/OnboardingHandbookPage'
import { WelcomePage } from './pages/WelcomePage'
import { OnboardingPage } from './pages/OnboardingPage'
import { OnboardingPacketPage } from './pages/OnboardingPacketPage'
import { OnboardingInductionPage } from './pages/OnboardingInductionPage'
import { OnboardingTemplatesPage } from './pages/OnboardingTemplatesPage'
import { OnboardingTypesPage } from './pages/OnboardingTypesPage'
import { OnboardingApprovalsPage } from './pages/OnboardingApprovalsPage'
import { MyNewHiresPage } from './pages/MyNewHiresPage'
import { MyOnboardingTasksPage } from './pages/MyOnboardingTasksPage'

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
  'onboarding-dashboard': <OnboardingDashboardPage />,
  onboarding: <OnboardingPage />,
  'my-onboarding-tasks': <MyOnboardingTasksPage />,
  'my-new-hires': <MyNewHiresPage />,
  'onboarding-approvals': <OnboardingApprovalsPage />,
  'onboarding-templates': <OnboardingTemplatesPage />,
  'onboarding-types': <OnboardingTypesPage />,
  'onboarding-handbook': <OnboardingHandbookPage />,
}

/** After signing in from a job link or a task owner's email (ONB-46), go back to that page. */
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
      (target === '/welcome' ||
        target.startsWith('/apply/') ||
        target.startsWith('/tests/') ||
        target.startsWith('/coding/') ||
        target.startsWith('/onboarding/my-tasks') ||
        /^\/interviews\/[^/]+\/feedback(\/details)?$/.test(target) ||
        /^\/candidates([/?]|$)/.test(target) ||
        /^\/offers\/[^/]+$/.test(target))
    )
      navigate(target, { replace: true })
  }, [ready, navigate])
}

/** A test link (or a new hire's invite, a task owner's email, or an interviewer's link) opened while signed out: sign in, then come back to it. */
function LoginForTest({ welcome = false }: { welcome?: boolean }) {
  const location = useLocation()
  useEffect(() => {
    try {
      sessionStorage.setItem(RETURN_TO_KEY, location.pathname + location.search)
    } catch {
      // Storage blocked: after sign-in the candidate finds the test on their home page.
    }
  }, [location.pathname, location.search])
  return <LoginPage welcome={welcome} />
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
        <Route path="/welcome" element={<WelcomePage candidate={state.candidate} />} />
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
        <Route path="/welcome" element={<LoginForTest welcome />} />
        <Route path="/onboarding/my-tasks" element={<LoginForTest />} />
        <Route path="/interviews/:id/feedback" element={<LoginForTest />} />
        <Route path="/interviews/:id/feedback/details" element={<LoginForTest />} />
        <Route path="/offers/:id" element={<LoginForTest />} />
        <Route path="/candidates" element={<LoginForTest />} />
        <Route path="/candidates/:id" element={<LoginForTest />} />
        <Route path="*" element={<LoginPage />} />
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
  const location = useLocation()
  const navigate = useNavigate()
  const [chosen, setChosen] = useState<Workspace | null>(storedWorkspace)
  const navigation = state.status === 'signed-in' ? state.me.navigation : []
  const available = workspacesOf(navigation)
  const fromPath = workspaceOfPath(location.pathname, navigation)
  // A link into a workspace opens that workspace; otherwise the one they chose; one workspace needs no choice.
  const workspace: Workspace | null =
    fromPath && available.includes(fromPath)
      ? fromPath
      : chosen && available.includes(chosen)
        ? chosen
        : available.length === 1
          ? available[0]
          : null

  useEffect(() => {
    if (workspace && available.length > 1) rememberWorkspace(workspace)
  }, [workspace, available.length])

  if (state.status !== 'signed-in') return null

  function open(next: Workspace) {
    setChosen(next)
    rememberWorkspace(next)
    navigate(homeOf(next, navigation))
  }

  // Someone with both workspaces picks one first; Admin screens and What's new stay reachable without choosing.
  if (available.length > 1 && !workspace && (location.pathname === '/' || location.pathname === '/login')) {
    return <ModuleChooser workspaces={available} onChoose={open} />
  }

  const hasDashboard = navigation.some((item) => item.key === 'dashboard')
  const home = workspace ? homeOf(workspace, navigation) : (navigation[0]?.path ?? '/')
  const redirectHome = home !== '/' && !(workspace === 'HIRING' && hasDashboard) && !(!workspace && hasDashboard)

  return (
    <AppShell workspace={workspace} workspaces={available} onSwitch={open}>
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
        {state.me.navigation.some((item) => item.key === 'onboarding') && (
          <Route path="/onboarding/packets/:id" element={<OnboardingPacketPage />} />
        )}
        {state.me.navigation.some((item) => item.key === 'my-onboarding-tasks' || item.key === 'onboarding' || item.key === 'my-new-hires') && (
          <Route path="/onboarding/induction/:id" element={<OnboardingInductionPage />} />
        )}
        {state.me.capabilities.includes('VIEW_CANDIDATES') && <Route path="/candidates/:applicationId" element={<CandidatePage />} />}
        {/* The hiring team asks on Candidates (ASK-10); their earlier answers stay here, without a menu entry. */}
        {state.me.capabilities.includes('VIEW_CANDIDATES') && <Route path="/ask" element={<AskPage />} />}
        <Route path="/offers/:id" element={<OfferPage />} />
        {/* Links sent before the screens were merged (ADR-0050). */}
        <Route path="/ai-reviews" element={<Navigate to="/reviews" replace />} />
        <Route path="/interview-requests" element={<Navigate to="/interviews" replace />} />
        {navigation.some((item) => item.key === 'my-reviews') && (
          <Route path="/coding-assignments" element={<Navigate to="/reviews?show=coding" replace />} />
        )}
        {redirectHome && <Route path="/" element={<Navigate to={home} replace />} />}
        <Route path="/whats-new" element={<WhatsNewPage />} />
        <Route path="/login" element={<Navigate to="/" replace />} />
        <Route path="*" element={<NoAccessPage />} />
      </Routes>
    </AppShell>
  )
}
