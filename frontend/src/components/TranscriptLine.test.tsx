import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { TranscriptLine } from './TranscriptLine'

describe('TranscriptLine (AINT-42)', () => {
  it('says where the transcript came from, warns when unsure and shows what was recognised', async () => {
    render(
      <TranscriptLine
        text="We moved to JBoss with JSP."
        info={{ source: 'google', confidence: 0.62, original: 'We moved to JPOSS with GSP.' }}
      />,
    )
    expect(screen.getByText(/Google Speech-to-Text · 62% sure/)).toBeInTheDocument()
    expect(screen.getByRole('note')).toHaveTextContent('Low confidence')
    expect(screen.getByText('Transcript: We moved to JBoss with JSP.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Show as recognised' }))
    expect(screen.getByText('Transcript: We moved to JPOSS with GSP.')).toBeInTheDocument()
  })

  it('labels a browser transcript as less accurate, without a warning when confidence is unknown', () => {
    render(<TranscriptLine text="Hello" info={{ source: 'browser', confidence: null, original: null }} />)
    expect(screen.getByText(/less accurate/)).toBeInTheDocument()
    expect(screen.queryByRole('note')).not.toBeInTheDocument()
  })
})
