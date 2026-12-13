# ADR-0046: New hires switch from their personal email to the company email

- **Status**: accepted
- **Date**: 2026-12-13
- **Relates to**: ADR-0037 (new-hire portal), ADR-0039 (portal invite), ADR-0045 (email ID task), ONB-37

## Context

A new hire starts with only their personal email: the invite goes there and they sign in to the portal with it.
During onboarding, someone creates their CodeWalnut email. The product owner asked that, once it exists, it is added
to the packet and the new hire signs in with it, and no longer with their personal email.

Sign-in routes staff-domain emails (codewalnut.com) to the staff app and rejects them if the person is not a
provisioned team member, so a new hire's company email was refused.

## Decision

1. **The packet records the company email** (`work_email`, with who set it and when). The owner of a task marked
   "Creates the company email" records it from My tasks, or a coordinator from the packet. The address must be on the
   company's domain, new (not a team member's account) and not another new hire's.
2a. **The switch waits for the task's checklist** (create the account, add to groups, send sign-in details). Until
   every item is ticked, the address is saved as waiting (`pending_work_email`): the personal email still opens the
   portal and the company email can't sign in yet. The last tick, or Mark done with everything ticked, finishes the
   task and switches the new hire. Mark done is refused while the address is missing or the checklist isn't ticked.
2. **The portal follows the company email.** Once set, the packet opens only for the company email. The personal
   email opens nothing and the portal says which email to use instead. A session signed in with the personal email
   loses access on its next request.
3. **Sign-in lets the company email in.** A staff-domain email that is not a team member's account, but is a new
   hire's company email, signs in as a new hire (the candidate session) and lands on their portal. Once HR adds them
   as a team member, the same email signs in to the staff app.
4. **The new hire is told** by email at the address they used until now, and by WhatsApp when set up. Later invites,
   induction messages, reminders and Meet invites go to the company email.
5. The starter template's "Create the company email ID" task is marked as the email task (V43). The personal email is
   kept on the packet for the record and for documents already shared.

## Consequences

- The new hire's applications, interviews and documents stay under their personal email; the portal under the company
  email shows only their onboarding.
- If the company email is entered wrongly, the coordinator corrects it on the packet; the new hire is told again at
  the previous address.
- Google Workspace accounts are still created outside the app; the app only records the address.
