# Folio — React document approvals

React + Vite, alongside the existing Spring Boot modular monolith. The UI includes an author
workspace, reviewer queue, draft editor, reviewer assignment, final decisions, and an activity timeline.

## Try it before connecting PostgreSQL

Prerequisites: Node.js 22.12+ (verified with Node 24) and pnpm 11.

From the repository root:

```powershell
pnpm --dir frontend install --frozen-lockfile
pnpm --dir frontend dev
```

Open [the local frontend](http://127.0.0.1:5173/) and choose **Explore the demo**.
Sample documents live only in memory. Reloading resets them. Use **View as** to switch between the
author and reviewer without losing the current visit's sample changes. Demo mode never calls the API.

Suggested walkthrough:

1. As Author, create a document and save it as a draft.
2. Edit the draft, choose Jordan as reviewer, and send it for review.
3. Switch to Reviewer, open that document, and approve it or reject it with a reason.
4. Inspect the status tracker and history; switch back to Author to see the same result.

The real sign-in form is separate from the demo. It requires the Spring Boot server and database;
the demo accounts are not real database accounts. Setup of your regular PostgreSQL connection can
be done after reviewing the frontend.

New users can choose **Create an account** on the sign-in screen. Sign-up collects name, email, password,
and password confirmation, creates an AUTHOR account, and signs in automatically. Reviewer access is
not self-selected. Duplicate email is explained without treating it as a document version conflict.
See [local PostgreSQL setup](../docs/LOCAL_DATABASE.md) for the password-prompting setup script.

## Connect to the real API

Run Spring Boot on port 8080 using the root README's database/dev account environment variables.
Keep Vite running on port 5173. Sign in with an existing database account, such as the development
author/reviewer if you enabled the dev seeder. Passwords are the ones you supplied to that seeder.

Vite proxies `/api` to `http://127.0.0.1:8080`. Override that target with `API_PROXY_TARGET` before
starting Vite if your backend uses another port. Same-origin browser requests avoid broad CORS rules.
The UI shows a reviewer dropdown populated by the author-only `/api/v1/reviewers` endpoint.

## Build one application

```powershell
pnpm --dir frontend build
.\scripts\test-with-local-postgres.ps1 -MavenPhase verify -MavenProfile with-ui
```

The `with-ui` Maven profile copies `frontend/dist` into Spring Boot's static resources. Once your
application database environment is configured, launch the combined JAR:

```powershell
java -jar target/module1-Api-0.0.1-SNAPSHOT.jar
```

Open [the combined application](http://localhost:8080/). The same origin serves both React and the API.
The normal Maven profile still supports building only the backend. Rebuild React before packaging
with `with-ui`; Maven deliberately does not download Node or run a second dependency installer.

## Security and behavior

- Live HTTP Basic credentials remain in a JavaScript closure for the active visit. No localStorage,
  sessionStorage, URL parameters, or persisted credentials. Reloading requires signing in again.
- Signing out discards the client credentials. There is no server login session to terminate.
- Every mutation first fetches `/api/v1/csrf`, then sends its returned token in the named header.
  The browser carries the matching HttpOnly, SameSite=Strict cookie. CSRF is enabled for every API
  client, including curl/Postman. Non-browser callers must now preserve that cookie and send the token.
- Roles hide inappropriate actions for usability. The backend still independently enforces roles,
  ownership, reviewer assignment, current version, validation, and state transitions.
- Version conflicts preserve the editor contents and explain that the document must be reloaded;
  no automatic retry overwrites another person's decision.
- Approval and rejection have an explicit confirmation step; rejection requires a reason.
- Status counts cover all accessible records. Title search deliberately covers the current loaded
  page, as labeled. Pagination and status filters use the API. Refresh checks for other users' updates.
- History includes creation metadata and the API's submission/decision events. It does not invent
  separate audit events for draft edits. Completed reviews cannot be reopened.
- Use HTTPS outside local development. Public sign-up creates authors; password reset and email verification are not implemented.

## Files worth reading

| File | Responsibility |
|---|---|
| `src/App.jsx` | Workspace, role-specific actions, editor, timeline, and guide |
| `src/api.js` | Real API requests, Basic credentials, CSRF, and useful failures |
| `src/demo.js` | Explicitly separate, in-memory workflow for exploration |
| `src/styles.css` | Responsive layout, focus indicators, status styles, reduced motion |
| `vite.config.js` | React compilation, local API proxy, and test environment |

Native HTML dialogs provide modal focus management. Inputs have labels, action messages announce
through live regions, and status badges contain text in addition to color. Google Fonts improve the
presentation when available; system fonts are the fallback.

## Verification

```powershell
pnpm --dir frontend test
pnpm --dir frontend build
```

Eight frontend tests cover sign-up and automatic sign-in, duplicate-email messaging, the author-to-reviewer approval journey, rejection reasons/history, empty
search results, connection failures, CSRF requests, and conflict behavior. The backend suite covers
the real cookie/token HTTP handshake and rejects mutations without CSRF even with valid credentials.
The complete `verify -Pwith-ui` run passed all 88 backend tests and built the combined executable JAR.
Desktop (1440px) and phone (390px) layouts were inspected in the local browser preview.

Rollup uses its official WebAssembly distribution through a pnpm override because Windows Application
Control on this machine blocks the native bundler module. This affects tooling, not the shipped UI.
See [Rollup's platform-independent alternative](https://rollupjs.org/migration).

## Five interview questions

1. Why must a browser UI handle CSRF even when the API uses stateless HTTP Basic?
2. Why keep passwords out of localStorage, and what does that imply when the page reloads?
3. Why are disabled buttons insufficient for authorization without backend checks?
4. How does sending a document version protect a user editing stale content?
5. How does a development proxy differ from serving React and Spring Boot from one origin?
