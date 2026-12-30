import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { OfferRow, OfferView } from '../api/offers'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch, type FakeRoute } from '../test/fakeFetch'

const hr: Me = {
  id: 'h1', email: 'people@codewalnut.test', name: 'Dev HR', roles: ['HR'], capabilities: ['VIEW_INTERVIEWS', 'RUN_HR_ROUNDS', 'MANAGE_OFFERS'],
  navigation: [{ key: 'offers', label: 'Offers', path: '/offers' }, { key: 'interviews', label: 'HR interviews', path: '/interviews' }],
}
const finance: Me = {
  id: 'f1', email: 'approver@codewalnut.test', name: 'Dev Finance', roles: ['APPROVER'], capabilities: ['APPROVE_OFFERS'],
  navigation: [{ key: 'offers', label: 'Offer approvals', path: '/offers' }],
}
const row: OfferRow = {
  id: 'o1', applicationId: 'a1', candidateName: 'Asha Example', openingTitle: 'React Developer', status: 'DRAFT', statusLabel: 'Draft', waitingOn: 'HR',
  joiningDate: '2027-02-01', replyBy: '2027-01-05', overdue: false, canDecide: false, updatedAt: '2026-12-24T10:00:00Z',
}
const view: OfferView = {
  offer: row, clientName: null, jobTitle: 'React Developer', fixedPay: 1250000, variablePay: 100000, joiningBonus: 0, noteForFinance: 'Within the band',
  madeBy: 'Dev HR', submittedAt: null, decidedBy: null, decidedAt: null, decisionNote: null, sentBy: null, sentAt: null, answeredAt: null, answerNote: null,
  hr: { expectedPay: '12 to 13 lakh', noticePeriod: '30 days', canJoinOn: null }, canEdit: true, canSend: false, canAnswer: false, canWithdraw: true,
  ownOffer: false, emailSubject: null, emailBody: null, notice: null,
}
const withFinance: OfferView = {
  ...view, submittedAt: '2026-12-24T11:00:00Z', canEdit: false, canWithdraw: false,
  offer: { ...row, status: 'WITH_FINANCE', statusLabel: 'With Finance', waitingOn: 'Finance', canDecide: true },
}

function open(me: Me, at: string, routes: FakeRoute[]) {
  const mock = fakeFetch([{ path: '/auth/session', body: { type: 'STAFF' } }, { path: '/me', body: me }, ...routes])
  render(
    <MemoryRouter initialEntries={[at]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
  return mock
}
const sent = (mock: ReturnType<typeof fakeFetch>, end: string) =>
  mock.mock.calls.filter(([url, init]) => String(url).endsWith(end) && init?.method === 'POST').map(([, init]) => (init!.body ? JSON.parse(String(init!.body)) : null))

describe('Offers (OFR-10…OFR-15)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('lets HR make the offer from what the HR round said, then send it to Finance', async () => {
    const mock = open(hr, '/offers', [
      { path: '/offers/o1', body: view },
      { path: '/offers', body: { canMake: true, offers: [], toMake: [{ applicationId: 'a1', candidateName: 'Asha Example', openingTitle: 'React Developer',
        hrInterviewId: 'i9', hr: view.hr }] } },
      { method: 'POST', path: '/applications/a1/offers', body: view },
      { method: 'POST', path: '/offers/o1/submit', body: withFinance },
    ])
    await userEvent.click(await screen.findByRole('button', { name: 'Make the offer' }))
    const form = screen.getByRole('form', { name: 'Offer' })
    expect(form).toHaveTextContent('expects 12 to 13 lakh · notice period 30 days')
    await userEvent.click(within(form).getByRole('button', { name: 'Save the offer' }))
    expect(within(form).getByRole('alert')).toHaveTextContent('fixed pay')
    await userEvent.type(within(form).getByLabelText('Fixed pay a year (₹)'), '12,50,000')
    await userEvent.type(within(form).getByLabelText('Variable pay a year (₹)'), '100000')
    expect(form).toHaveTextContent('Total a year: ₹13,50,000')
    await userEvent.click(within(form).getByRole('button', { name: 'Save the offer' }))
    expect(await screen.findByRole('heading', { name: 'Offer: Asha Example' })).toBeInTheDocument()
    expect(sent(mock, '/applications/a1/offers')[0]).toMatchObject({ jobTitle: 'React Developer', fixedPay: 1250000, variablePay: 100000, joiningBonus: 0 })
    await userEvent.click(await screen.findByRole('button', { name: 'Send to Finance' }))
    expect(await screen.findByText('With Finance')).toBeInTheDocument()
  })

  it('shows Finance what waits for them, and approves only the figures they saw', async () => {
    const mock = open(finance, '/offers', [
      { method: 'POST', path: '/offers/o1/approve', body: { ...withFinance, offer: { ...withFinance.offer, status: 'APPROVED', statusLabel: 'Approved, not sent yet', canDecide: false } } },
      { path: '/offers/o1', body: withFinance },
      { path: '/offers', body: { canMake: false, toMake: [], offers: [withFinance.offer] } },
    ])
    expect(await screen.findByRole('heading', { name: 'Offer approvals' })).toBeInTheDocument()
    expect(document.body).not.toHaveTextContent('₹')
    await userEvent.click(within(screen.getByRole('list', { name: 'Waiting for your approval' })).getByRole('link', { name: 'Review the offer' }))
    expect(await screen.findByText('₹12,50,000')).toBeInTheDocument()
    expect(screen.getByText('₹13,50,000')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Approve' }))
    expect(await screen.findByText('Approved, not sent yet')).toBeInTheDocument()
    expect(sent(mock, '/approve')).toEqual([{ seen: '2026-12-24T11:00:00Z' }])
  })

  it('sends it back only with a reason', async () => {
    const mock = open(finance, '/offers/o1', [
      { method: 'POST', path: '/offers/o1/send-back', body: { ...withFinance, decidedBy: 'Dev Finance', decidedAt: '2026-12-24T12:00:00Z', decisionNote: 'Above the band',
        offer: { ...withFinance.offer, status: 'SENT_BACK', statusLabel: 'Sent back by Finance', canDecide: false } } },
      { path: '/offers/o1', body: withFinance },
    ])
    await userEvent.click(await screen.findByRole('button', { name: 'Send back' }))
    await userEvent.click(screen.getByRole('button', { name: 'Send back to HR' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Write a reason first.')
    expect(sent(mock, '/send-back')).toEqual([])
    await userEvent.type(screen.getByLabelText(/What should HR change/), 'Above the band')
    await userEvent.click(screen.getByRole('button', { name: 'Send back to HR' }))
    expect(await screen.findByText('Above the band')).toBeInTheDocument()
    expect(sent(mock, '/send-back')).toEqual([{ reason: 'Above the band' }])
  })

  it('shows HR the exact email before sending the approved offer, then takes the answer', async () => {
    const approved: OfferView = { ...withFinance, canSend: true, canEdit: true, emailSubject: 'Your offer from CodeWalnut', emailBody: 'Hi Asha, we would like to offer you…',
      offer: { ...row, status: 'APPROVED', statusLabel: 'Approved, not sent yet' } }
    const out: OfferView = { ...approved, canSend: false, canEdit: false, canAnswer: true, sentAt: '2026-12-24T13:00:00Z', sentBy: 'Dev HR', notice: 'Emailed to Asha.',
      offer: { ...row, status: 'SENT', statusLabel: 'Sent to the candidate', waitingOn: 'Candidate' } }
    const mock = open(hr, '/offers/o1', [
      { method: 'POST', path: '/offers/o1/send', body: out },
      { method: 'POST', path: '/offers/o1/answer', body: { ...out, canAnswer: false, answeredAt: '2026-12-26T10:00:00Z', offer: { ...out.offer, status: 'ACCEPTED', statusLabel: 'Accepted' } } },
      { path: '/offers/o1', body: approved },
      { path: '/auth/config', body: { googleEnabled: true, devUsers: [], onboardingUrl: 'https://onboarding.example' } },
    ])
    expect(await screen.findByText('Hi Asha, we would like to offer you…')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Email the offer' }))
    expect(await screen.findByText('Emailed to Asha.')).toBeInTheDocument()
    expect(sent(mock, '/send')).toEqual([{ email: true }])
    await userEvent.click(screen.getByRole('button', { name: 'They accepted' }))
    await userEvent.click(screen.getByRole('button', { name: 'Save: they accepted' }))
    expect(await screen.findByText(/Next: onboarding/)).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: 'Start it in Onboarding Grove' })).toHaveAttribute('href', 'https://onboarding.example/onboarding')
    expect(sent(mock, '/answer')).toEqual([{ accepted: true, note: '' }])
  })
})
