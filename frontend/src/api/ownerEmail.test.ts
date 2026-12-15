import { describe, expect, it } from 'vitest'
import { ownerEmailNotice } from './onboarding'

describe('✉️ Email owner notice (ONB-38)', () => {
  it('says who was emailed, who wasn’t, and when Google needs connecting', () => {
    expect(ownerEmailNotice({ sent: ['Priya', 'Ravi'], notSent: [], connectGoogle: false })).toBe('Emailed Priya, Ravi.')
    expect(ownerEmailNotice({ sent: ['Priya'], notSent: ['Old IT: no longer an active user'], connectGoogle: false })).toBe(
      'Emailed Priya. Not emailed: Old IT: no longer an active user.',
    )
    expect(ownerEmailNotice({ sent: [], notSent: [], connectGoogle: true })).toContain('Connect Google')
    expect(ownerEmailNotice({ sent: [], notSent: [], connectGoogle: false })).toBe('No open tasks with an owner to email.')
  })
})
