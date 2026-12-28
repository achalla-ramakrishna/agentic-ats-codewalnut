import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { PackReadiness } from './PackReadiness'

afterEach(() => vi.unstubAllGlobals())

describe('PackReadiness (INT-47, INT-57, INT-58)', () => {
  it('says what the interviewers are emailed, and that something missing does not stop the booking', async () => {
    fakeFetch([
      {
        path: '/interview-readiness?applicationIds=a1&round=IN_PERSON',
        body: [{ applicationId: 'a1', candidateName: 'Asha Pack', has: ['Résumé', 'Coding pull request', 'AI code review'], missing: ['AI interview'], copied: ['Dev Recruiter', 'Dev Hiring Manager'] }],
      },
    ])
    render(<PackReadiness applicationIds={['a1']} round="IN_PERSON" />)
    const box = await screen.findByRole('status')
    expect(box).toHaveTextContent('Emailed to the interviewers, never to the candidate')
    expect(box).toHaveTextContent('Copied: Dev Recruiter, Dev Hiring Manager.')
    expect(box).toHaveTextContent('Résumé, Coding pull request, AI code review (not there yet: AI interview)')
    expect(box).toHaveTextContent('You can still book.')
  })

  it('names each candidate when there are several, and leaves the note out when nothing is missing', async () => {
    fakeFetch([
      {
        path: '/interview-readiness?applicationIds=a1,a2',
        body: [
          { applicationId: 'a1', candidateName: 'Asha Pack', has: ['Résumé'], missing: [], copied: [] },
          { applicationId: 'a2', candidateName: 'Ravi Test', has: [], missing: [], copied: [] },
        ],
      },
    ])
    render(<PackReadiness applicationIds={['a1', 'a2']} round={null} />)
    const box = await screen.findByRole('status')
    expect(box).toHaveTextContent('Asha Pack: Résumé')
    expect(box).toHaveTextContent('Ravi Test: Nothing from the earlier steps yet')
    expect(box).not.toHaveTextContent('You can still book.')
    expect(box).not.toHaveTextContent('Copied')
  })
})
