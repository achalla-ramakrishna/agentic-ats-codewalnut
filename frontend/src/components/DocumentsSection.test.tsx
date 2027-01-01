import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { DocumentsSection } from './DocumentsSection'

const show = (documents: object[]) => {
  fakeFetch([
    { path: '/candidates/c1/documents', body: documents },
    { path: '/candidates/c1/document-requests', body: [] },
  ])
  render(<DocumentsSection candidateId="c1" candidateEmail="asha@example.com" canEdit canSeeIds={false} onChanged={vi.fn()} onRequested={vi.fn()} />)
}

describe('DocumentsSection', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('INT-62: shows the résumé the ATS made under its own name, with nothing to upload there', async () => {
    show([{ id: 'd1', kind: 'GENERATED_RESUME', fileName: 'ATS Generated - Asha Sample.pdf', contentType: 'application/pdf', sizeBytes: 900, uploadedBy: null, uploadedAt: '2027-01-02T05:00:00Z' }])
    const made = (await screen.findByText('ATS Generated résumé')).closest<HTMLElement>('.card')!
    expect(made).toHaveTextContent('ATS Generated - Asha Sample.pdf')
    expect(made.querySelector('input')).toBeNull()
    // Their own one is still missing.
    expect(screen.getByText('Original résumé').closest('.card')).toHaveTextContent('Not uploaded yet')
  })

  it('INT-62: says nothing about it when there is none', async () => {
    show([])
    await screen.findByText('Original résumé')
    expect(screen.queryByText('ATS Generated résumé')).not.toBeInTheDocument()
  })
})
