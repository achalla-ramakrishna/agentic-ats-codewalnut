# Deploy to Railway

One Railway service runs the app (API + React UI from one Docker image), plus
Railway's MySQL. Railway rebuilds on every push to `main`.

## Quick start — preview with sample data (no Google setup)

1. **New Project → Deploy from GitHub repo →**
   `achalla-ramakrishna/agentic-ats-codewalnut`, branch `main`.
2. In the same project: **+ New → Database → Add MySQL**.
3. Click the **app** service (not MySQL) → **Variables** → **Raw Editor**,
   paste these three lines, and set your own access code:

   ```
   MYSQL_URL=${{MySQL.MYSQL_URL}}
   SPRING_PROFILES_ACTIVE=demo
   ATS_DEMO_ACCESS_CODE=choose-a-long-code-here
   ```

   `MySQL` must match your database service's name on the canvas (type `${{`
   and Railway suggests the right one). The access code needs 12+ characters.
4. App service → **Settings → Networking → Generate Domain**.
5. Wait for the deploy to turn green, open the domain, pick a sample user under
   **Preview login**, enter the access code.

That's it. Demo mode holds sample data only — don't add real candidates.

If a deploy fails: app service → **Deployments → View logs**. The last lines
say why (usually a typo in a variable). `https://<domain>/api/v1/health` shows
`{"status":"ok"}` when the app is up.

## Later — real sign-in with Google

When the app is ready for real use, replace demo mode with Google sign-in.

### Google Cloud Console

1. [console.cloud.google.com](https://console.cloud.google.com/) → create a
   project (e.g. "CodeWalnut ATS").
2. **APIs & Services → OAuth consent screen** → user type **External**
   (candidates use personal Gmail). App name, support email, and your Railway
   domain under authorised domains. Scopes: `openid`, `email`, `profile` only
   (non-sensitive, no Google review). Then **Publish app** — while it is in
   *Testing* only listed test users can sign in.
3. **APIs & Services → Credentials → Create credentials → OAuth client ID** →
   **Web application** → authorised redirect URI:
   `https://<your-railway-domain>/login/oauth2/code/google`

### Google Calendar and Gmail (interviews and candidate email)

Same Google Cloud project and OAuth client as sign-in:

1. **APIs & Services → Library →** enable **Google Calendar API** and
   **Gmail API**.
2. **Credentials →** your OAuth client **→ Authorised redirect URIs →** add
   `https://<your-railway-domain>/oauth2/callback/google-calendar`
   (keep the sign-in one too).
3. **OAuth consent screen → Data access → Add scopes →**
   `https://www.googleapis.com/auth/calendar.events` and
   `https://www.googleapis.com/auth/gmail.send`. Both are *sensitive*
   scopes: until Google verifies the app, staff see "Google hasn't verified
   this app" once when connecting — click **Advanced → Go to … (unsafe)**.
   Candidates never see this; they are only asked for name and email.

No new Railway variables: this uses the same `GOOGLE_CLIENT_ID` /
`GOOGLE_CLIENT_SECRET`. Deploy logs then say `Google Calendar and Gmail:
ENABLED`. (Set `ATS_GOOGLE_CALENDAR_ENABLED=false` to switch both off.)

Each staff member clicks **Connect Google (Calendar & Gmail)** the first time
they schedule or email in a session. Interviews go on *their* calendar and
emails go from *their* Gmail, so replies land in their inbox (ADR-0005,
ADR-0006). `gmail.send` can only send — the app never reads anyone's mailbox.

### AI assistant (optional)

On an opening, recruiters can type "sagar, sucheth and amogh are shortlisted"
or ask "who has worked on Spring Boot projects?" and click **Ask Scout**. The same
key turns on **Upload résumés**, AI match scores and suggestions (ADR-0010).

1. **console.anthropic.com** → sign in → **API keys** → **Create key**.
   Add a payment method under **Billing** (each instruction costs a fraction
   of a rupee to a few rupees, depending on the opening's size).
2. Railway variable (app service): `ANTHROPIC_API_KEY=<the key>` → Deploy.

Without the key the **Ask Scout** and **Upload résumés** buttons simply don't
appear. Set `ATS_AI_WORKERS` (default 3) to read more résumés at a time.

**Which model each feature uses** (optional variables; the defaults keep costs low):

| Variable | Feature | Default |
| --- | --- | --- |
| `CLAUDE_MODEL` | Every AI feature below, unless it has its own variable | `claude-haiku-5-5` (the cheapest) |
| `ATS_MODEL_RESUMES` | Reading résumés and match scores | `CLAUDE_MODEL` (~₹0.2 a résumé on Haiku) |
| `ATS_MODEL_READ_CHECK` | AI interview "sounds read out?" check after each answer | `CLAUDE_MODEL` |
| `ATS_MODEL_RANKING` | Ranking a Naukri import | `CLAUDE_MODEL` |
| `ATS_MODEL_ASK` | Scout (Home, Candidates, the team chat) and the assistant | `CLAUDE_MODEL` |
| `ATS_MODEL_CALL` | The 15-minute AI call: the next question after each answer (keep it fast) | `CLAUDE_MODEL` |
| `ATS_MODEL_CODE_REVIEW` | The AI's review of a candidate's code (ASMT-58) | `CLAUDE_MODEL` (about 3 to 5 cents a review with its independent check, more for very large work; `claude-opus-5-6` is about $1–1.50 and needs 30-day data retention at Anthropic, ADR-0057) |
| `ATS_ASSISTANT_MODEL` | Everything else: AI interview reviews, drafting questions, tests and kits, client résumés | `CLAUDE_MODEL` |

Set any of them to `claude-haiku-5-5`, `claude-sonnet-5-5` or `claude-opus-5-5` and redeploy. A feature's own
variable wins over `CLAUDE_MODEL`, so remove it to let `CLAUDE_MODEL` apply. Haiku calls go without
server-side fallbacks (Haiku doesn't offer them).

**Reading candidates' code** (ASMT-58) needs no key: public repositories on GitHub are read as anyone can. `ATS_GITHUB_TOKEN` is
optional: a fine-grained token with no permissions at all raises GitHub's limit for commit messages and check results from
60 to 5,000 an hour. Without it a score sheet may say that commits aren't known.

### AI interview videos (needed for AI interviews)

Candidates' recorded answers are saved as files, not in MySQL (ADR-0030). Give them a disk that
survives redeploys:

1. Click the **app** service → **Settings** → **Volumes** → **+ New volume** → mount path `/data`.
   Size: about 50–60 MB per completed interview (a 5 GB volume holds roughly 75; 330 interviews need about
   20 GB). The AI interview tab shows the space left and warns under 1 GB.
2. Variables: `ATS_MEDIA_DIR=/data/media` and `RAILWAY_RUN_UID=0` → Deploy. Railway mounts
   volumes as root and the app runs as a non-root user, so without `RAILWAY_RUN_UID=0` it can't
   write there (Railway's volume docs, "Permissions").

Reviewers' AI interview verdicts are emailed internally to `ATS_REVIEW_EMAIL_TO`: a comma-separated list of
addresses and/or `ADMINS` and `RECRUITERS`; `-someone@codewalnut.com` leaves a person out. Default: `ADMINS,RECRUITERS`.

iPhones and Safari can't play the WebM that Chrome records, so the first time an answer is played there the
app makes an MP4 copy with ffmpeg (installed in the Docker image) and keeps it on the same volume; that copy is
about the size of the original, and only answers watched on an iPhone or Safari get one.

Without a volume, interviews still work but the videos disappear on the next deploy. If the folder
isn't writable, the app logs an error at start-up ("Can't write interview videos to …") and saves
to a temporary folder instead. With
`ANTHROPIC_API_KEY` set, the interview agent drafts the questions and reviews each interview (a few
rupees each); without it a basic review by rules is shown.

### Hiring Autopilot (sends while nobody is signed in)

The Autopilot (opening → 🤖 Autopilot) needs one Google account to send emails and Meet invites from, e.g.
`hiring@codewalnut.com`.

1. Google Cloud Console → **OAuth consent screen**: add the scope `.../auth/calendar.freebusy` (to see when
   interviewers are free) and make sure the app is **In production**. In *Testing*, Google expires the Autopilot's
   access after 7 days.
2. Optional: Railway → Variables → `ATS_SECRET_KEY` = a long random string, used to encrypt the stored Google token
   (otherwise a key is derived from the Google client secret; changing either means connecting the account again).
   `ATS_PUBLIC_URL` is only needed if the app's address isn't Railway's public domain.
3. In the app: opening → 🤖 Autopilot → **Connect the account it sends from** → sign in as that account → allow.
4. Interviewers' calendars must share free/busy within the Google Workspace (the default) for the Autopilot to avoid
   their meetings; otherwise it books the first slot in the candidate's windows.
5. **Emails and Google Meet (PIPE-60, optional):** in Google Cloud, enable the **Gmail API** and the **Google Meet REST
   API**, and add the scopes `.../auth/gmail.readonly` and `.../auth/meetings.space.readonly` to the OAuth consent screen.
   Gmail's is a *restricted* scope: unless the consent screen is *Internal*, connecting shows an "unverified app" warning
   until Google verifies the app. Then connect the account again with **Allow Gmail** on Home, and allow everything Google
   lists. The app checks the account when someone opens it and every hour from 9:30 to 18:30 India time; `ATS_HIRING_SYNC_CRON`
   changes the times (`0 30 9-18 * * *`).

### Onboarding Grove

Onboarding is its own app (ADR-0059). Old onboarding links here lead to it; `ATS_ONBOARDING_URL` is its address (default:
CodeWalnut's). **Move every packet still in use before deploying the version without onboarding**: the button that moves them
(*Move to Onboarding Grove*) is gone after that.

### Transcribing answers with Google Speech-to-Text (recommended for AI interviews)

The browser's own speech recognition often mishears Indian English and technical terms (JBoss, JSP, Facelets). With
this set up, Grove transcribes every spoken answer again on the server before the AI review, with Indian English and
hints from the question and the job description. About US$0.016 per minute of speech (roughly ₹25 for a 20-minute
interview); the first 60 minutes a month are free.

1. Google Cloud Console → the same project as sign-in → **APIs & Services → Library** → enable **Cloud Speech-to-Text
   API**. Billing must be on for the project.
2. **APIs & Services → Credentials → Create credentials → API key**. Edit it → **API restrictions → Restrict key** →
   tick only **Cloud Speech-to-Text API** → Save.
3. Railway → app service → **Variables**: `GOOGLE_SPEECH_API_KEY` = the key. Optional: `ATS_SPEECH_LANGUAGE`
   (default `en-IN`), `ATS_SPEECH_MODEL` (default `latest_long`).
4. For interviews already taken: opening → 🎥 AI interview → **🎙 Transcribe again with Google** (re-runs the AI
   review with the new transcripts).

Without the key, the browser's transcript is kept as before. Needs ffmpeg in the image (already in the Dockerfile).

### WhatsApp (optional)

Works with no setup: ticking **WhatsApp** in a candidate chat opens WhatsApp
with the message ready and the recruiter presses Send.

To send automatically from CodeWalnut's own WhatsApp number and get replies
inside the ATS, set up the **WhatsApp Business Platform** (Meta Cloud API):

1. **business.facebook.com** → verify CodeWalnut as a business. Then
   **developers.facebook.com → My Apps → Create app → Business** and add the
   **WhatsApp** product.
2. **WhatsApp → API Setup**: add and verify the phone number to send from
   (a number not already used on the WhatsApp app). Note the **Phone number
   ID**.
3. **Business settings → System users**: create a system user, give it the
   app and the WhatsApp account, and generate a **permanent token** with
   `whatsapp_business_messaging` and `whatsapp_business_management`.
4. **WhatsApp Manager → Message templates → Create**: category **Utility**,
   name `candidate_message`, language **English**, body:
   `Hi {{1}}, this is CodeWalnut about your application for {{2}}: {{3}}`
   Submit it and wait for approval.
5. Railway variables (app service):
   ```
   WHATSAPP_ACCESS_TOKEN=<permanent token>
   WHATSAPP_PHONE_NUMBER_ID=<phone number id>
   ```
   (`WHATSAPP_TEMPLATE_NAME` / `WHATSAPP_TEMPLATE_LANGUAGE` only if you used
   a different name or language.)
6. Replies and delivery receipts: **WhatsApp → Configuration → Webhook**:
   callback URL `https://<your-railway-domain>/webhooks/whatsapp`, verify
   token = any long random string; subscribe to **messages**. Add to Railway:
   ```
   WHATSAPP_VERIFY_TOKEN=<the same random string>
   WHATSAPP_APP_SECRET=<App settings → Basic → App secret>
   ```

Meta charges per conversation. Free text is only allowed within 24 hours of
the candidate's last WhatsApp message; otherwise the approved template is
used (the app picks automatically).

### Railway variables (app service)

Remove `SPRING_PROFILES_ACTIVE` and `ATS_DEMO_ACCESS_CODE`, keep `MYSQL_URL`,
and add:

```
ATS_ALLOWED_DOMAINS=codewalnut.com
ATS_BOOTSTRAP_ADMINS=you@codewalnut.com
GOOGLE_CLIENT_ID=<client id>
GOOGLE_CLIENT_SECRET=<client secret>
```

- `ATS_AUTO_JOIN_DOMAINS` — domains whose people get a staff account the first time they sign in with Google, without
  an admin adding them (e.g. `leadwalnut.com`). `ATS_AUTO_JOIN_ROLE` is the role they get (default `RECRUITER`; e.g.
  `HIRING_MANAGER`, `AI_INTERVIEW_REVIEWER`). Admins change anyone's roles, or deactivate them, under Users. The
  Google OAuth consent screen must be External (published) for accounts outside codewalnut.com to sign in.
- `ATS_ALLOWED_DOMAINS` — staff domains. Staff must be added by an Admin; any
  other Google account signs in as a candidate.
- `ATS_BOOTSTRAP_ADMINS` — becomes Admin on first sign-in and adds everyone
  else under **Users**.

Never set `SPRING_PROFILES_ACTIVE=dev` on Railway.

### Check it worked

- Deploy logs show `Google sign-in: ENABLED` (if they say `DISABLED`, the two
  `GOOGLE_…` variables are missing or misspelt on the **app** service).
- The login page shows **Continue with Google**.
- If Google shows `redirect_uri_mismatch`, or you land back on the login page
  with an error, the login page prints the exact redirect URI to register —
  copy it into the Google client's **Authorised redirect URIs**.

## Troubleshooting (lessons from the first deploy)

- **Candidates got "Request failed (401)" while uploading** an AI interview answer: before 2026-11-25, sign-ins
  lived in the app's memory and every deploy signed everyone out. They're now kept in MySQL, so deploys don't.
  The deploy that switched over signed everyone out once (the cookie changed from `JSESSIONID` to `SESSION`).

| Symptom | Cause | Fix |
| --- | --- | --- |
| Variables changed but nothing happens | Railway **stages** variable edits ("Apply N changes") | Click the purple **Deploy** button |
| Deployment Details still shows old variables | That tab shows the *running* deployment's snapshot | Wait for the new deployment to become Active |
| Deploy fails right after editing variables | `MYSQL_URL` got deleted in the Raw Editor | Add `MYSQL_URL=${{MySQL.MYSQL_URL}}` back |
| Log says `Google sign-in: DISABLED` | `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` missing on the **app** service | Add them, Deploy |
| Google: `invalid_client` / "OAuth client was not found" | Client ID mistyped, or client in another Google Cloud project | Use Google's **copy** button — never retype the ID |
| Secret contains `","javascript_origins"…` | Pasted from the downloaded JSON file | Paste only the `GOCSPX-…` value |
| Google: `redirect_uri_mismatch` | Redirect URI not registered exactly | Add `https://<domain>/login/oauth2/code/google` (no trailing slash); wait a few minutes |
| "Sign-in was refused" for a colleague | Staff must be added first | Admin adds them under **Users** |
| Connect Google (Calendar & Gmail): `redirect_uri_mismatch` | Calendar callback not registered | Add `https://<domain>/oauth2/callback/google-calendar` |
| Scheduling says "Google Calendar refused … API is enabled" | Calendar API off in the project | Enable **Google Calendar API**, retry |
| Emailing says "Gmail refused to send … API is enabled" | Gmail API off, or the Gmail box was unticked on Google's consent screen | Enable **Gmail API**; connect again and tick "Send email on your behalf" |
| Google: "Access blocked: … admin" when connecting | Workspace admin restricts third-party apps | In Google Admin → Security → API controls, mark the app as trusted |
| No Meet link on the interview | Meet disabled for the account in Workspace | Enable Google Meet for users in Google Admin |

## Reference

- Instead of `MYSQL_URL` you can set `DB_URL` (JDBC form), `DB_USERNAME` and
  `DB_PASSWORD`; `DB_URL` wins if both are set.
- Flyway creates and upgrades the schema on each start.
- Health check: `/api/v1/health` (configured in `railway.json`).
