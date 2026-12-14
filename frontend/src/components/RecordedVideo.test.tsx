import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { RecordedVideo } from './VideoAnswer'

describe('Recorded answers on iPhones (AINT-36)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('offers the MP4 copy first where WebM won’t play, and second elsewhere', () => {
    vi.spyOn(HTMLMediaElement.prototype, 'canPlayType').mockReturnValue('')
    const { unmount } = render(<RecordedVideo src="/v/1" mp4="/v/1?as=mp4" label="Answer" />)
    let sources = screen.getByLabelText('Answer').querySelectorAll('source')
    expect([...sources].map((s) => s.getAttribute('src'))).toEqual(['/v/1?as=mp4', '/v/1'])
    unmount()

    vi.spyOn(HTMLMediaElement.prototype, 'canPlayType').mockReturnValue('maybe')
    render(<RecordedVideo src="/v/1" mp4="/v/1?as=mp4" label="Answer" />)
    sources = screen.getByLabelText('Answer').querySelectorAll('source')
    expect([...sources].map((s) => s.getAttribute('src'))).toEqual(['/v/1', '/v/1?as=mp4'])
  })

  it('plays a local recording directly', () => {
    render(<RecordedVideo src="blob:abc" label="Yours" />)
    expect(screen.getByLabelText('Yours')).toHaveAttribute('src', 'blob:abc')
  })
})
