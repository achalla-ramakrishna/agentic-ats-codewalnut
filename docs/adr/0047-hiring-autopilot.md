# ADR-0047: A hiring Autopilot that moves candidates forward and sends soft rejections

- **Status**: accepted
- **Date**: 2026-12-18
- **Relates to**: AGENTS.md "AI is advisory", ADR-0011 (test scores), ADR-0030 (AI interviews), PIPE-40, ASMT-52, PIPE-43

## Context

With hundreds of applicants per opening, every step (send the Coffee Chat, then the AI interview, then the coding
assignment, ask for interview times, book the Meet, chase people, say no kindly) waited for someone to click. The
product owner asked for an agent that "keeps moving forward, instead of a manual intervention", that books the human
interview on Google Meet with our interviewers, and that sends soft rejection emails to people who don't make it.

The house rule was that scores never auto-advance or auto-reject. This ADR records the owner's decision to relax it,
and the safeguards that go with it.

## Decision

1. **Opt-in, per opening, by a person.** A hiring-team member turns the Autopilot on for one opening and sets its rules
   (minimum résumé match, Coffee Chat and AI interview bars, whether a reviewer's Select is needed, the coding
   assignment, the interviewers). It acts as that person (their permissions, their name in notes) and stops if they
   lose the right to manage openings.
2. **Rules, not model judgement.** The Autopilot is deterministic code reading thresholds a person chose; scores
   between the "go on" and "reject below" bars wait for a person. By default a reviewer's Select is required before
   the coding assignment or interview.
3. **Forward steps run on their own**: sending the next screening (Coffee Chat, AI Tech Interview, coding assignment),
   asking for interview times (which moves the candidate to Selected for interview), booking the Meet in the first slot
   inside the candidate's windows where the interviewers are free, and reminders. It never moves anyone to Interviewed,
   Shortlisted, Offer sent or Joined.
4. **Rejections need approval by default.** A candidate who scores below the reject bar, gets a reviewer's Don't
   progress or a coding No hire, or misses a deadline by two days is *proposed* for a soft rejection; a person sends
   them (one by one or all). Sending without asking is a separate, visible setting. A dismissed proposal isn't made
   again for that candidate.
5. **One sending account.** Because Grove otherwise sends only as the signed-in person, the Autopilot uses one Google
   account connected for it (e.g. hiring@codewalnut.com) with offline access; its refresh token is stored encrypted
   (AES-GCM, `ATS_SECRET_KEY` or a key derived from the Google client secret) and can be disconnected.
6. **Everything is logged and reported.** Each action goes to the opening's Autopilot activity log, the candidate's
   own history where it changes something, and a digest email (at most every three hours) to the people chosen.

## Consequences

- Candidates move faster and the team decides only where judgement is needed.
- The bars matter: a badly set threshold sends tests (or proposes rejections) to the wrong people. The defaults are
  conservative and rejections are approved by a person unless turned off.
- The OAuth app must be published (not in Testing) or Google expires the Autopilot's access after seven days.


## Addendum: Onboarding Autopilot and inbox reading (ONB-41, PIPE-50)

The same connected account drives an Onboarding Autopilot, which only sends reminders, escalations, Day-1 checks and induction Meet invites. If the account also grants `gmail.readonly`, the Autopilot reads its inbox. It only takes reversible, low-risk steps on its own: notes, importing CVs, and one 2-day extension when a candidate asks for more time. Withdrawals and reschedules are flagged for a person. Emails are treated as untrusted data. Only emails from known candidates or new hires, recaps and CVs reach the model. Since ADR-0053 the inbox is read together with the calendar, when someone opens the app and three times a day.
