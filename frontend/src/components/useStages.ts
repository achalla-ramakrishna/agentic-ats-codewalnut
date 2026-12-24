import { useEffect, useState } from 'react'
import { getStages, type StageOption } from '../api/tracker'

let cache: StageOption[] | null = null
/** One request, however many components ask before it is back. */
let asking: Promise<StageOption[]> | null = null

/** Stage list from the server (single source of truth), fetched once per page load. */
export function useStages(): StageOption[] {
  const [stages, setStages] = useState<StageOption[]>(cache ?? [])
  useEffect(() => {
    if (cache) return
    asking ??= getStages().finally(() => {
      asking = null
    })
    asking
      .then((s) => {
        cache = s
        setStages(s)
      })
      .catch(() => undefined)
  }, [])
  return stages
}
