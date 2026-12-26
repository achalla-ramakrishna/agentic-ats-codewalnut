import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Welcome, YourTask } from '../api/newHire'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

const payroll: YourTask = {
  id: 't1',
  title: 'Your payroll details',
  description: 'So you are paid from your first month.',
  categoryLabel: 'Payroll',
  dueDate: '2027-01-02',
  overdue: false,
  done: false,
  asks: [
    { key: 'ifsc', label: 'IFSC code', hint: null, type: 'TEXT', documentKind: null, documentLabel: null, required: true },
    { key: 'bank', label: 'Bank and branch', hint: null, type: 'TEXT', documentKind: null, documentLabel: null, required: true },
  ],
  answers: [],
  whoSees: 'Seen only by HR and Ravi (payroll).',
}

const welcome: Welcome = {
  packetId: 'p1',
  companyName: 'CodeWalnut',
  firstName: 'Asha',
  jobTitle: 'Java Developer',
  clientName: 'Sabre',
  joiningDate: '2027-01-11',
  daysToJoin: 10,
  percentComplete: 20,
  completed: false,
  contact: { name: 'Priya Test', email: 'priya@codewalnut.test' },
  nextTaskId: 't1',
  yourTasks: [payroll],
  teamTasks: [{ title: 'Laptop and accessories', categoryLabel: 'Laptop and equipment', owner: 'Ravi', done: false, statusLabel: 'To do', dueDate: null }],
  suggestedQuestions: ['Who will see my bank details?'],
}

const session = [
  { path: '/auth/session', body: { type: 'CANDIDATE' } },
  { path: '/candidate/me', body: { id: 'c1', email: 'asha.test@gmail.com', name: 'Asha Test' } },
  { path: '/portal/onboarding', body: { packets: [welcome] } },
]

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('WelcomePage (ONB-11)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('reads what the new hire writes, lets them check it, and saves only when they confirm', async () => {
    const fetchMock = fakeFetch([
      ...session,
      {
        method: 'POST',
        path: '/portal/onboarding/tasks/t1/read',
        body: {
          values: [
            { key: 'ifsc', label: 'IFSC code', value: 'HDFC0001234' },
            { key: 'bank', label: 'Bank and branch', value: 'HDFC Bank' },
          ],
          documentKey: null,
          note: null,
          ai: true,
        },
      },
      {
        method: 'PUT',
        path: '/portal/onboarding/tasks/t1/answers',
        body: {
          ...payroll,
          done: true,
          answers: [
            { key: 'ifsc', label: 'IFSC code', type: 'TEXT', value: 'HDFC0001234', documentId: null, documentKind: null },
            { key: 'bank', label: 'Bank and branch', type: 'TEXT', value: 'HDFC Bank, Koramangala', documentId: null, documentKind: null },
          ],
        },
      },
    ])
    renderAt('/welcome')

    expect(await screen.findByRole('heading', { name: 'Welcome, Asha' })).toBeInTheDocument()
    expect(screen.getByText('in 10 days', { exact: false })).toBeInTheDocument()
    expect(screen.getByText('Laptop and accessories')).toBeInTheDocument()
    // No form: one box for their own words.
    expect(screen.queryByLabelText('IFSC code')).not.toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Tell us in your own words'), 'IFSC HDFC0001234, HDFC Bank')
    await userEvent.click(screen.getByRole('button', { name: 'Read it' }))

    // What was read is shown to check and correct; nothing has been saved yet.
    expect(await screen.findByText('Read by AI · please check')).toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === 'PUT')).toBe(false)
    const bank = screen.getByLabelText('Bank and branch')
    fireEvent.change(bank, { target: { value: 'HDFC Bank, Koramangala' } })
    await userEvent.click(screen.getByRole('button', { name: 'Looks right, save' }))

    expect(await screen.findByText('Saved 2 details.', { exact: false })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Undo' })).toBeInTheDocument()
    const put = fetchMock.mock.calls.find(([, init]) => init?.method === 'PUT')
    expect(JSON.parse(String(put?.[1]?.body))).toEqual({
      values: { ifsc: 'HDFC0001234', bank: 'HDFC Bank, Koramangala' },
    })
    expect(screen.getByText("You've done everything we need")).toBeInTheDocument()
  })

  it('answers questions with their source, or names who to ask', async () => {
    fakeFetch([
      ...session,
      {
        method: 'POST',
        path: '/portal/onboarding/packets/p1/ask',
        body: { answer: "I don't know that one.", sources: [], confident: false, handOff: { name: 'Priya Test', email: 'priya@codewalnut.test' }, ai: true },
      },
    ])
    renderAt('/welcome')

    await userEvent.click(await screen.findByRole('button', { name: 'Who will see my bank details?' }))
    expect(await screen.findByText("I don't know that one.")).toBeInTheDocument()
    expect(screen.getByText('Priya Test can help:', { exact: false })).toBeInTheDocument()
  })

  it('takes a new hire straight to their onboarding after signing in', async () => {
    fakeFetch([...session, { path: '/tracker/mine', body: [] }])
    renderAt('/')
    expect(await screen.findByRole('heading', { name: 'Welcome, Asha' })).toBeInTheDocument()
  })

  it('sends a new hire whose onboarding moved to its new address (ONB-48)', async () => {
    const address = 'https://onboarding.codewalnut.test/welcome'
    fakeFetch([
      { path: '/portal/onboarding', body: { packets: [], movedTo: ['asha@codewalnut.test'], newAddress: address } },
      ...session.filter((r) => r.path !== '/portal/onboarding'),
    ])
    renderAt('/welcome')
    expect(await screen.findByRole('heading', { name: 'Your onboarding has a new home' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Open my onboarding' })).toHaveAttribute('href', address)
    expect(screen.queryByRole('button', { name: /Sign out and use/ })).not.toBeInTheDocument()
  })

  it('sends someone signing in with their personal email to their new company email (ONB-37)', async () => {
    fakeFetch([
      ...session.slice(0, 2),
      { path: '/portal/onboarding', body: { packets: [], movedTo: ['asha.test@codewalnut.com'] } },
      { path: '/tracker/mine', body: [] },
    ])
    renderAt('/')
    expect(await screen.findByRole('heading', { name: 'Sign in with your codewalnut.com email' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Sign out and use asha.test@codewalnut.com' })).toBeInTheDocument()
  })
})
