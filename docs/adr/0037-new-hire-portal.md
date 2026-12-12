# ADR-0037: The new hire's portal: no forms, AI reads, the new hire confirms

- **Status**: accepted
- **Date**: 2026-12-12
- **Relates to**: ADR-0032 (onboarding module), ADR-0034 (companies), ADR-0036 (AI-first UX rules), AUTH-18

## Context

New hires should finish their part of onboarding quickly, on a phone, without filling in forms, and get answers to
their questions without waiting for HR. Their details (bank, family members for insurance, ID documents) are
personal data, and AGENTS.md forbids storing ID numbers as fields.

## Decision

1. **Sign-in.** A new hire signs in with Google using the email on their packet (a personal Gmail is fine), through
   the existing candidate sign-in (AUTH-18). The invite is a link to `/welcome` that HR copies and sends. The portal
   shows only packets whose email matches the signed-in account, in any company; each request then runs as the
   company that owns the packet (ADR-0034). Cancelled packets are hidden.
2. **Tasks the new hire does.** A task is done by STAFF (assigned to a person) or by the NEW_HIRE. A new-hire task
   lists what it asks for: short or long text, a date, or a document of one kind. Coordinators set this on templates
   and packets. There is no form: the new hire uploads a document or photo, or writes in their own words; the
   assistant reads it into the items; the new hire checks and corrects the values on a card and saves (ADR-0036,
   rule 3). Nothing is saved before they confirm. "Type the details instead" opens the same card empty, for people
   who prefer it or when the AI is off. The task is done when every needed item is answered.
3. **No ID numbers as text.** Templates can't ask for an Aadhaar, PAN, account, card or passport number as text; ask
   for the document. The AI is told never to output those numbers, the server drops any reading that looks like one
   (a PAN, or 9 or more digits outside phone and UAN items), and refuses to save one. Bank details are read from the
   cancelled cheque or passbook (new document kind BANK_PROOF, an ID document).
4. **Who sees answers.** Coordinators see every answer on the packet. The owner of a staff task sees the answers of
   the new-hire tasks of the same kind in that packet (payroll sees the payroll details). Files open through the
   packet, audited; ID documents also need VIEW_ID_DOCUMENTS, which the Onboarding coordinator role now has and
   which now belongs to no single module.
5. **Questions.** The new hire asks in plain words. Answers come only from the company's onboarding handbook (articles
   coordinators write) and the new hire's own packet, name their source, and say so when they don't know, with
   the packet creator as the person to ask. Questions are not stored; the audit records that one was asked and
   whether it was answered.
6. **AI on or off.** With `ANTHROPIC_API_KEY`, Claude reads uploads (PDF, Word, JPG, PNG) and answers questions
   (`ATS_MODEL_NEW_HIRE`, default the shared model). Without it, and in dev and demo, a built-in helper reads
   "label: value" lines and simple patterns (IFSC, phone, dates) and answers with the best-matching article. AI output
   is labelled "Read by AI · please check" or "AI answer".

## Consequences

- The starter template now has four new-hire tasks (employment details, documents, payroll details, who to cover in
  insurance); the staff tasks that use them stay with their owners. Packets already started keep their copy.
- A new-hire task with nothing to ask (e.g. "Read the handbook") is marked done by the new hire.
- New hires' documents are stored on their candidate record (the application's candidate, else one by email, created
  if needed), so the existing document rules and retention apply.
- Not yet: emailing the invite automatically, reminders, e-signatures, WhatsApp answers and Indian languages.
