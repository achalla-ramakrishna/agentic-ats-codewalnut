import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { DayPerson } from '../api/tracker'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch, type FakeRoute } from '../test/fakeFetch'
import { StartOfDay } from './StartOfDay'

const ago = (days: number) => new Date(Date.now() - days * 86_400_000 - 1000).toISOString()
const person = (name: string, more: Partial<DayPerson> = {}): DayPerson => ({
  applicationId: `a-${name}`, name, phone: null, jobId: 'j1', jobTitle: 'Java Developer', why: ['Résumé match 91%'],
  since: ago(1), next: 'CALL', action: 'Arrange the call', link: null, ...more,
})
const day = {
  closest: {
    total: 2,
    people: [
      person('Asha Example', { why: ['Passed the coding assignment', 'AI interview 82', 'Notice: 30 days'], since: ago(12), next: 'IN_PERSON', action: 'Book interview',
        phone: '+91 90000 00001' }),
      person('Ravi Example', { why: ['Did well in the AI interview, and nobody is reviewing it'], since: ago(30), next: null, action: 'See the answers', link: '/ai-reviews/i1' }),
    ],
  },
  fresh: { total: 30, people: Array.from({ length: 7 }, (_, i) => person(`New ${i + 1}`)) },
  contacted: 3,
}

function open(body: unknown = day, more: FakeRoute[] = [], capabilities = ['MANAGE_JOBS', 'MESSAGE_CANDIDATES']) {
  const mock = fakeFetch([
    ...more,
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: { id: 'u1', email: 'r@codewalnut.test', name: 'Dev Recruiter', roles: ['RECRUITER'], capabilities, navigation: [] } },
    { path: '/home/start-of-day', body },
  ])
  render(
    <MemoryRouter>
      <AuthProvider>
        <StartOfDay openings={[{ id: 'j1', title: 'Java Developer' }, { id: 'j2', title: 'React Developer' }]} />
      </AuthProvider>
    </MemoryRouter>,
  )
  return mock
}

describe('New people to start with (PIPE-59, PIPE-72)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('PIPE-72: lists only new people, with why, how long and one button; the others are in the table above', async () => {
    const people = [person('Asha Example', { why: ['Résumé match 91%', '6 Years', 'Notice: 30 days'], since: ago(12), phone: '+91 90000 00001' })]
    open({ ...day, fresh: { total: 1, people } })
    const [first] = within(await screen.findByRole('list', { name: 'New people to start with' })).getAllByRole('listitem')
    expect(within(first).getByRole('link', { name: 'Asha Example' })).toHaveAttribute('href', '/candidates/a-Asha Example')
    expect(first).toHaveTextContent('6 Years · Notice: 30 days · added 12 days ago')
    expect(within(first).getByRole('link', { name: '+91 90000 00001' })).toHaveAttribute('href', 'tel:+919000000001')
    expect(within(first).getByRole('button', { name: 'Arrange the call: Asha Example' })).toBeInTheDocument()
    expect(screen.queryByText('Ravi Example')).not.toBeInTheDocument()
  })

  it('INT-60: opens the email for the résumé when that comes first', async () => {
    const people = [person('Ravi Example', { next: null, action: 'Ask for the résumé', link: '/candidates/a-Ravi?write=resume_request' })]
    open({ ...day, fresh: { total: 1, people } })
    expect(await screen.findByRole('link', { name: 'Ask for the résumé: Ravi Example' })).toHaveAttribute('href', '/candidates/a-Ravi?write=resume_request')
    expect(screen.queryByRole('button', { name: /: Ravi Example$/ })).toHaveAccessibleName('Spoke to them: Ravi Example')
  })

  it('shows five new people first, and the others on demand', async () => {
    open()
    const fresh = await screen.findByRole('list', { name: 'New people to start with' })
    expect(within(fresh).getAllByRole('listitem')).toHaveLength(5)
    expect(fresh).toHaveTextContent('added 1 day ago')
    fireEvent.click(screen.getByRole('button', { name: 'Show 2 more' }))
    expect(within(fresh).getAllByRole('listitem')).toHaveLength(7)
    expect(screen.getByRole('link', { name: 'See everyone on Hiring steps' })).toHaveAttribute('href', '/interviews')
  })

  it('says when we last emailed a new person, and nothing when we never did', async () => {
    const people = [person('Emailed Example', { emailedAt: ago(5) }), person('Today Example', { emailedAt: ago(0) }), person('Never Example', { emailedAt: null })]
    open({ ...day, fresh: { total: 3, people } })
    const [first, second, third] = within(await screen.findByRole('list', { name: 'New people to start with' })).getAllByRole('listitem')
    expect(first).toHaveTextContent('Résumé match 91% · emailed 5 days ago')
    expect(second).toHaveTextContent('emailed today')
    expect(third).not.toHaveTextContent('emailed')
  })

  it('records that you spoke to someone and reads the list again', async () => {
    const mock = open({ ...day, fresh: { total: 1, people: [person('Asha Example')] } }, [{ method: 'POST', path: '/applications/a-Asha Example/contacts', body: {} }])
    fireEvent.click(await screen.findByRole('button', { name: 'Spoke to them: Asha Example' }))
    const dialog = screen.getByRole('dialog', { name: 'Spoke to Asha Example' })
    fireEvent.change(within(dialog).getByLabelText('How'), { target: { value: 'WHATSAPP' } })
    fireEvent.change(within(dialog).getByLabelText(/What was said/), { target: { value: 'Free on Friday' } })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Save' }))
    expect(await screen.findByRole('status')).toHaveTextContent('They come back to this list in two days')
    const post = mock.mock.calls.find(([, init]) => init?.method === 'POST')
    expect(JSON.parse(String(post?.[1]?.body))).toEqual({ how: 'WHATSAPP', note: 'Free on Friday' })
    await waitFor(() => expect(mock.mock.calls.filter(([url]) => String(url).endsWith('/home/start-of-day'))).toHaveLength(2))
  })

  it('looks at one opening, and says so when nobody is waiting', async () => {
    const mock = open({ closest: { total: 0, people: [] }, fresh: { total: 0, people: [] }, contacted: 0 })
    expect(await screen.findByText('Nobody new with a good match.')).toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('Opening'), { target: { value: 'j2' } })
    await waitFor(() => expect(mock.mock.calls.some(([url]) => String(url).endsWith('/home/start-of-day?jobId=j2'))).toBe(true))
  })

  it('says when the list could not be loaded', async () => {
    open(undefined, [{ path: '/home/start-of-day', status: 500, body: { error: 'Something went wrong' } }])
    expect(await screen.findByRole('alert')).toBeInTheDocument()
  })
})
