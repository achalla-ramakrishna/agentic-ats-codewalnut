import { createContext, useContext } from 'react'

export interface ScoutHandle {
  /** False while the AI key isn't set up, or for someone who can't ask. */
  available: boolean
  /** Goes up when something Scout prepared was done, so the lists on screen load again. */
  version: number
  /** Opens the chat and asks this. */
  ask: (question: string) => void
  /** Opens an earlier chat. */
  show: (chatId: string) => void
}

export const ScoutContext = createContext<ScoutHandle>({ available: false, version: 0, ask: () => undefined, show: () => undefined })

/** ASK-14: the one chat with Scout, for the page that is open. */
export const useScout = () => useContext(ScoutContext)
