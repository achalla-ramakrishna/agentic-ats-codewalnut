# Offers & placements

| | |
| --- | --- |
| **ID prefix** | OFR |
| **Status** | First release done (OFR-10 to OFR-15); letters, e-sign and placements later |
| **Chunk** | 7 (placements export v1) |
| **Owner** | TBD |
| **Related** | [requisitions.md](requisitions.md), [client-submissions.md](client-submissions.md) |
| **Last updated** | 2026-12-24 |

## Summary

Close the hire. When CodeWalnut is the employer (internal and client-deployed
hires), the ATS produces the offer, runs approvals and e-signature. For direct
placements the client makes the offer and the ATS tracks it through to joining
and the guarantee period.

## Users

| Role | Uses this feature to |
| --- | --- |
| HR | Make, send and close offers |
| Finance (role `APPROVER`) | Approve every offer, or send it back with a reason |
| Recruiter | See where the offer stands; see the pay for openings they own |
| Account Manager | Track client offers for direct placements |
| Candidate | Review, e-sign or decline |

## User stories

- **OFR-S1** As a Recruiter, I want to generate an offer letter from a template
  with the agreed CTC so that offers go out quickly and error-free.
- **OFR-S2** As an Approver, I want to approve offers above the band so that
  compensation stays in policy.
- **OFR-S3** As an Account Manager, I want to track a direct placement to the
  candidate's start date so that we know when to invoice.

## Requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| OFR-01 | Offer (CodeWalnut as employer): template with merge fields, CTC breakdown, joining date, expiry date; for client-deployed hires also bill rate and margin (internal only). | MVP |
| OFR-02 | Approval chain by thresholds (vs. requisition budget band, level); approvers notified. | MVP |
| OFR-03 | E-sign via provider; statuses: draft → pending approval → approved → sent → accepted / declined / expired / withdrawn. | MVP |
| OFR-04 | Expiry reminders to candidate and Recruiter; revise-and-resend creates a new version. | MVP |
| OFR-05 | Direct placement: record client offer status (made, accepted, declined), agreed start date; no CodeWalnut letter. | MVP |
| OFR-06 | On acceptance / joining: application → Hired / Placed, requisition headcount decremented, hand-off to HRMS (v1). | MVP |
| OFR-07 | Placement record: start date, guarantee end date, replacement flag if the hire leaves within guarantee. | v1 |
| OFR-08 | Export placements for invoicing. | v1 |
| OFR-09 | Invoicing inside the ATS. | Later |
| OFR-10 | **HR makes the offer** (`MANAGE_OFFERS`; *Offers*) once the HR round is accepted, or the hiring team marked it passed (PIPE-58), next to what the candidate said there: job title, fixed pay, variable pay and joining bonus in rupees a year, joining date, reply-by date, a note for Finance. One open offer per candidate. | Done |
| OFR-11 | **Finance approves every offer** (`APPROVE_OFFERS`; *Offer approvals*): approve, or send back with a reason. There is no threshold. Nobody approves an offer they made or submitted, and an approval counts only for the figures that person was looking at. Finance sees an offer once HR submits it. If nobody has the Finance role, admins are asked. | Done |
| OFR-12 | **Only an approved offer can be sent.** Sending shows the exact email first (from the sender's Gmail), or records that it was sent another way, and sets the stage to Offer sent. Changing an approved offer takes it back to Finance. Setting "Offer sent" by hand is refused, except for direct placements and for an admin recording an offer made outside ATS Grove. | Done |
| OFR-13 | **The answer**: HR records accepted or declined, or withdraws with a reason. Accepted leads to onboarding, which HR starts in Onboarding Grove (a link on the offer and on the candidate's last step, ADR-0059). An offer past its reply-by date is marked. A rejected candidate's offer can't be sent. | Done |
| OFR-14 | **Who sees the pay**: HR, Finance, admins, the recruiter who owns the opening and the client's account managers, on the offer's page only. Never in lists, Home, the candidate's page, notes, emails to staff, logs or the audit log. Opening an offer is audited (OFFER_VIEWED), as is every step. | Done |
| OFR-15 | **Direct placements** have no CodeWalnut offer: the client makes it, and the hiring team sets the stage. | Done |

## Business rules

- Offer compensation is visible only to HR, Admin, the owning Recruiter, the
  Account Manager for that client and Finance (OFR-14).
- Viewing or changing offer compensation is audited.

## Edge cases & failure states

- E-sign provider down → offer stays "approved, not sent" with retry.
- Candidate accepts after expiry → Recruiter must re-issue.

## Acceptance criteria

- **OFR-AC1** Given an offer above threshold, then it cannot be sent until all
  approvers approve.
- **OFR-AC3** Given an approved offer, when HR changes it, then it needs a new approval
  before it can be sent. (Done.)
- **OFR-AC4** Given someone made an offer, then they can't approve it, even as an
  admin. (Done.)
- **OFR-AC2** Given a direct-placement job, when the client selects a
  candidate, then no CodeWalnut offer letter can be generated and client-offer
  tracking starts.

Tests: `OfferFlowTest`, `HomeFlowTest` (backend); `OffersPage.test.tsx` (frontend).

## Data

Built: `Offer` (table `offer`, V69). Planned: `Placement` (v1).

## API

`GET /offers`, `GET/PUT /offers/{id}`, `POST /applications/{id}/offers`,
`POST /offers/{id}/submit|approve|send-back|send|answer|withdraw`.

Planned: `POST /webhooks/esign`.

## Open questions

- [x] Offer approval thresholds? None: Finance approves every offer (2026-12-24).
- [ ] Existing HRMS and e-sign provider?

## Change log

| Date | Change |
| --- | --- |
| 2026-12-30 | OFR-13: an accepted offer leads to Onboarding Grove, its own app (ADR-0059) |
| 2026-12-26 | OFR-10: an HR round marked passed by the hiring team counts (PIPE-58) |
| 2026-12-24 | HR makes the offer, Finance approves every one, HR sends it and records the answer (OFR-10 to OFR-15, ADR-0050) |
| 2026-09-25 | Created from SPEC.md |
