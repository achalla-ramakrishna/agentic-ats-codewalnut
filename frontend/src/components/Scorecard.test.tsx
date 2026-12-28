import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { JourneyStep } from '../api/openingDashboard'
import type { Scorecard as Card, ScorecardVersion } from '../api/takeHome'
import type { ApplicationRow } from '../api/tracker'
import { fakeFetch } from '../test/fakeFetch'
import { CandidateSteps } from './CandidateSteps'
import { Scorecard } from './Scorecard'

const version = (over: Partial<ScorecardVersion> = {}): ScorecardVersion => ({
  id: 'v2', number: 2, finishedAt: '2026-12-28T10:00:00Z', score: 78, most: 100, outdated: false, evidence: 'The AI read the code, nobody ran it', standard: 'December 2026',
  workLabel: 'Pull request 3', workUrl: 'https://github.com/ravi/repo/pull/3', commit: '0123456789abcdef', commitUrl: 'https://github.com/ravi/repo/tree/0123456789abcdef',
  checked: true, corrected: 2, note: null, summary: 'Strong search, thin tests.',
  scores: [{ label: 'Requirements and correctness', points: 26, most: 30, reason: 'The main path is right.' }],
  strengths: [{ title: 'Queries', text: 'The database pages.', severity: null }], gaps: [{ title: 'Tests', text: 'None for wrong input.', severity: 'HIGH' }],
  nextStep: 'Have them run the tests while you watch.', toCheck: [], testsRun: null, ...over,
})

const card = (over: Partial<Card> = {}): Card => ({
  takeHomeId: 't1', state: 'REVIEWED', problem: null, workLabel: 'Pull request', workUrl: 'https://github.com/ravi/repo/pull/3', pending: true,
  versions: [version(), version({ id: 'v1', number: 1, score: 61, finishedAt: '2026-12-20T10:00:00Z' })], ...over,
})

const show = () => render(<Scorecard takeHomeId="t1" name="Ravi Sample" />)

describe('The scorecard under the coding step (ASMT-59)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('sits under Step 3 and leaves the step’s own status alone', async () => {
    fakeFetch([{ path: '/take-homes/t1/scorecard', body: card() }])
    const step = (over: Partial<JourneyStep>): JourneyStep => ({
      key: 'CALL', label: '15 min call', state: 'DONE', result: null, who: null, at: null, links: [], mark: null, notes: [], ...over,
    })
    render(
      <MemoryRouter>
        <CandidateSteps
          row={{ id: 'a1', name: 'Ravi Sample', stage: 'SCREENING' } as ApplicationRow}
          steps={[step({}), step({ key: 'CODING', label: 'Coding assignment', state: 'NOW', result: 'Handed in', scorecard: 't1' })]}
          canEdit
          canMessage={false}
          onChanged={() => {}}
        />
      </MemoryRouter>,
    )
    const [call, coding] = screen.getAllByRole('listitem')
    const one = await within(coding).findByRole('group', { name: 'Scorecard: Ravi Sample' })
    expect(one).toHaveTextContent('78/100')
    expect(coding).toHaveTextContent('In progress')
    expect(coding).not.toHaveTextContent('Passed')
    expect(within(call).queryByRole('group')).not.toBeInTheDocument()
  })

  it('shows where the review stands, the version that was read and a link that stays', async () => {
    fakeFetch([{ path: '/take-homes/t1/scorecard', body: card() }])
    show()
    const one = await screen.findByRole('group', { name: 'Scorecard: Ravi Sample' })
    expect(one).toHaveTextContent('Scored by the AI')
    expect(one).toHaveTextContent('Your team hasn’t decided yet')
    expect(one).toHaveTextContent('Version 2 · 28 Dec 2026')
    expect(one).toHaveTextContent('The AI read the code, nobody ran it')
    expect(one).not.toHaveTextContent('Check this before you decide')
    expect(within(one).getByRole('link', { name: 'Pull request 3, version 0123456' })).toHaveAttribute('href', 'https://github.com/ravi/repo/tree/0123456789abcdef')
    expect(within(one).getByRole('link', { name: 'View scorecard' })).toHaveAttribute('href', '/api/v1/code-reviews/v2/score-sheet.pdf')
  })

  it('says what to check first in full, without opening the sheet', async () => {
    const toCheck = [{ title: 'Tests removed', text: 'One commit removes three tests.', severity: null }]
    fakeFetch([{ path: '/take-homes/t1/scorecard', body: card({ versions: [version({ toCheck })] }) }])
    show()
    const one = await screen.findByRole('group', { name: 'Scorecard: Ravi Sample' })
    expect(one).toHaveTextContent('Check this before you decide')
    expect(one).toHaveTextContent('Tests removed: One commit removes three tests.')
  })

  it('previews areas, strengths, gaps, the next step and the earlier scorecards', async () => {
    fakeFetch([{ path: '/take-homes/t1/scorecard', body: card() }])
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'Preview' }))
    expect(screen.getByRole('row', { name: /Requirements and correctness 26\/30 The main path is right/ })).toBeInTheDocument()
    expect(screen.getByText(/Queries: The database pages/)).toBeInTheDocument()
    expect(screen.getByText(/Tests: None for wrong input/)).toHaveTextContent('High:')
    expect(screen.getByText(/Have them run the tests while you watch/)).toBeInTheDocument()
    expect(screen.getByText(/only comparable between people who had the same task/)).toHaveTextContent('corrected 2 things')
    expect(screen.getByRole('link', { name: 'Version 1: 61/100' })).toHaveAttribute('href', '/api/v1/code-reviews/v1/score-sheet.pdf')
    await userEvent.click(screen.getByRole('button', { name: 'Close preview' }))
    expect(screen.queryByText(/Have them run the tests/)).not.toBeInTheDocument()
  })

  it.each([
    [card({ state: 'SUBMITTED', pending: false, versions: [] }), 'Submitted, not reviewed yet'],
    [card({ state: 'BLOCKED', problem: 'The repository is private.', pending: false, versions: [] }), 'Access blocked'],
    [card({ state: 'READING', pending: false, versions: [] }), 'The AI is reading the code'],
  ])('says so while there is no score', async (body, text) => {
    fakeFetch([{ path: '/take-homes/t1/scorecard', body }])
    show()
    const one = await screen.findByRole('group', { name: 'Scorecard: Ravi Sample' })
    expect(one).toHaveTextContent(text)
    if (body.problem) expect(one).toHaveTextContent(body.problem)
    expect(one).not.toHaveTextContent('/100')
    expect(within(one).queryByRole('link', { name: 'View scorecard' })).not.toBeInTheDocument()
  })

  it('records that someone ran the tests', async () => {
    const run = { by: 'Mira Sample', at: '2026-12-28T11:00:00Z', passed: true, note: 'mvn verify: 9 pass' }
    const fetchMock = fakeFetch([
      { path: '/code-reviews/v2/tests-run', method: 'POST', body: card({ state: 'VERIFIED', versions: [version({ testsRun: run })] }) },
      { path: '/take-homes/t1/scorecard', body: card() },
    ])
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'I ran the tests' }))
    const form = screen.getByRole('dialog')
    expect(within(form).getByRole('button', { name: 'Save' })).toBeDisabled()
    await userEvent.type(within(form).getByRole('textbox'), 'mvn verify: 9 pass')
    await userEvent.click(within(form).getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Tests verified')).toBeInTheDocument()
    expect(screen.getByRole('group', { name: 'Scorecard: Ravi Sample' })).toHaveTextContent(/Mira Sample ran the tests on .*: they passed\. mvn verify: 9 pass/)
    const call = fetchMock.mock.calls.find(([u]) => String(u).endsWith('/tests-run'))
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({ passed: true, note: 'mvn verify: 9 pass' })
  })
})
