import { PageHeader } from '../components/ui'
import { TakeHomeList } from '../components/TakeHomeList'

/** ASMT-52: every take-home coding assignment the viewer can see (all for the hiring team; their own for reviewers). */
export function CodingAssignmentsPage() {
  return (
    <div className="stack">
      <PageHeader
        title="Coding assignments"
        description="Take-home assignments from the Greenfield and Repair repositories: sent, opened, pull request handed in, reviewed."
      />
      <TakeHomeList />
    </div>
  )
}
