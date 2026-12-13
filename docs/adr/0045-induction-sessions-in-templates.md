# ADR-0045: Learning steps become Induction sessions, written once in the template

- **Status**: accepted
- **Date**: 2026-12-13
- **Relates to**: ADR-0041 (steps and readiness plan), ADR-0042 (Induction Program), ADR-0044 (mentor role), ONB-36

## Context

The starter template had the learning as separate steps next to the Induction program: Agentic engineering, Great
pull requests, Tech stack, Client and domain, Architecture. The same topics were also sessions of the induction, so
each new hire saw them twice. The product owner asked for these to live under the Induction task, with artifacts
for each that are shared with the new joinee, and for a template task to create the company email ID, assigned to
a named person.

## Decision

1. **One Induction program task holds all the learning.** Its sessions are Agentic engineering, Great pull
   requests, Tech stack training, Client induction, Domain training and Project architecture. The separate learning
   steps are removed from CodeWalnut's starter template (V42). Packets already started keep their tasks.
2. **Sessions are written once in the template**: a title, what it covers, and materials (uploaded files). A new
   packet's sessions take the template's description, and its materials are shared with the new hire from the
   start. Trainers, times and the quiz stay per hire (ADR-0042); a session the last hire had for the same client
   still brings its quiz and exercise.
3. **The readiness plan feeds the induction.** Learning it drafts comes back as sessions, not tasks. A tech-stack
   session (for example "Front end: React") takes the place of the generic "Tech stack training"; a session with a
   template session's name replaces its description. Mentor, practical and Day 1 tasks stay tasks.
4. **A "Create the company email ID" task** in the Laptop, ID and access step, due ten days before joining, with no
   owner in the template. HR sets the owner in the template editor once that person has an onboarding role.

## Consequences

- A new hire sees one Induction program with every session and its materials, instead of the same topic twice.
- Template materials are stored like other onboarding files (company-scoped) and referenced by the template; a
  packet's session copies the reference, so later template edits don't change packets already started.
- Session descriptions in the template replace the built-in defaults, so editing them changes what every later new
  hire reads.
