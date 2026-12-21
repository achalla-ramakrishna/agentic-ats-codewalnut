import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { EvaluationSheetButton } from './EvaluationSheetButton'

describe('EvaluationSheetButton (PIPE-52)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('previews the sheet and emails it to the chosen people', async () => {
    const fetchMock = fakeFetch([
      { method: 'POST', path: '/applications/a1/evaluation-sheet', body: { sent: 2, to: ['me@codewalnut.test', 'final@codewalnut.test'] } },
      {
        path: '/applications/a1/evaluation-sheet',
        body: { subject: 'Evaluation: Tahir — Java', body: 'EVALUATION SHEET\n6. Team notes', hire: false, to: ['me@codewalnut.test'] },
      },
    ])
    render(<EvaluationSheetButton applicationId="a1" />)
    await userEvent.click(screen.getByRole('button', { name: '📋 Evaluation sheet' }))
    expect(await screen.findByLabelText('Evaluation sheet')).toHaveTextContent('Team notes')
    await userEvent.type(screen.getByLabelText('Send the sheet to'), ', final@codewalnut.test')
    await userEvent.click(screen.getByRole('button', { name: 'Send' }))
    expect(await screen.findByText('Sent to me@codewalnut.test, final@codewalnut.test.')).toBeInTheDocument()
    const post = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!
    expect(JSON.parse(post[1]!.body as string)).toEqual({ to: ['me@codewalnut.test', 'final@codewalnut.test'] })
  })
})
