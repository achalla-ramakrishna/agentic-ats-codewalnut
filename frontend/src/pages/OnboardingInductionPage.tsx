import { useEffect, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router-dom'
import { getOptions, type Person } from '../api/onboarding'
import { InductionPanel } from '../components/InductionPanel'
import { Card, PageHeader } from '../components/ui'

/** One new hire's Induction Program, for their mentor and trainers (ONB-33); coordinators also see it on the packet. */
export function OnboardingInductionPage() {
  const { id = '' } = useParams()
  const from = new URLSearchParams(useLocation().search).get('from')
  const [people, setPeople] = useState<Person[] | undefined>(undefined)
  const [mentors, setMentors] = useState<Person[] | undefined>(undefined)

  useEffect(() => {
    // Coordinators can pick trainers; mentors and trainers see names only.
    getOptions()
      .then((o) => {
        setPeople(o.assignees)
        setMentors(o.mentors)
      })
      .catch(() => setPeople(undefined))
  }, [])

  return (
    <div className="stack">
      <Link to={from === 'mentoring' ? '/onboarding/mentoring' : '/onboarding/my-tasks'}>
        {from === 'mentoring' ? '← My new hires' : '← My onboarding tasks'}
      </Link>
      <PageHeader title="Induction program" description="Sessions, materials, recordings, quizzes and exercises." />
      <Card>
        <InductionPanel packetId={id} people={people} mentors={mentors} />
      </Card>
    </div>
  )
}
