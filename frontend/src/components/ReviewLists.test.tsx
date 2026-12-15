import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { ReviewLists } from './ReviewLists'

describe('Review lists (AINT-39)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows each reviewer’s list and assigns the next N waiting in an opening', async () => {
    const fetchMock = fakeFetch([
      { path: '/ai-reviews/reviewers', body: [
        { name: 'Atul', email: 'atul@codewalnut.test', toReview: 3, reviewed: 1 },
        { name: 'Dhaval', email: 'dhaval@codewalnut.test', toReview: 0, reviewed: 0 },
      ] },
      { path: '/ai-reviews/assign', method: 'POST', body: { assigned: 10, emailResult: 'Emailed Dhaval the list.' } },
    ])
    const onChanged = vi.fn()
    render(<ReviewLists jobs={[['j1', 'Java Developer'], ['j2', 'Senior Java Developer']]} jobId="j2" version={0} onChanged={onChanged} />)
    expect(await screen.findByText('3 to review · 1 reviewed')).toBeInTheDocument()
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Reviewer' }), 'dhaval@codewalnut.test')
    await userEvent.click(screen.getByRole('button', { name: 'Assign' }))
    expect(await screen.findByText('Put 10 on Dhaval’s list. Emailed Dhaval the list.')).toBeInTheDocument()
    const post = fetchMock.mock.calls.find(([u, i]) => String(u).includes('/ai-reviews/assign') && i?.method === 'POST')
    expect(JSON.parse(String(post?.[1]?.body))).toEqual({ reviewerEmail: 'dhaval@codewalnut.test', count: 10, jobId: 'j2', email: true })
    expect(onChanged).toHaveBeenCalled()
  })
})
