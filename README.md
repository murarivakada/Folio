# Document Approval Management API

A Java 21 / Spring Boot modular monolith built incrementally for backend interview preparation.
The existing Department exercise remains available alongside the new modules.

## Current checkpoint: all planned development phases complete

Public author sign-up is now included. For your regular PostgreSQL connection, use the
[local database setup guide](docs/LOCAL_DATABASE.md). Its script prompts for your admin password
locally, creates a dedicated database/login, and starts the app without putting credentials in source.

The project now also includes a React UI: [frontend setup and walkthrough](frontend/README.md).
Try the in-memory demo before configuring your application database. React shows the complete author
and reviewer flow and can later sign in to this same API. Build it into the Java application with the
optional `with-ui` Maven profile.

Browser support update (2026-12-02): CSRF is now enabled. Before POST/PUT/PATCH/DELETE requests,
call `GET /api/v1/csrf`, preserve its cookie, and send the returned token in the returned header name.
React does this automatically. Existing curl/Postman examples need that step for mutations.

Implemented:

- PostgreSQL JDBC configuration and Flyway schema migrations.
- User accounts, documents, and approval-event entity mappings.
- Repositories, lazy relationships, UTC-capable timestamps, and a document version field.
- PostgreSQL integration tests for migrations, mappings, and database constraints.
- Database-backed HTTP Basic authentication, BCrypt password hashing, and route role checks.
- `GET /api/v1/me`, returning the authenticated user's public identity.
- Development-only account creation and authentication/authorization integration tests.
- Draft creation, retrieval, pagination, filtering, and editing with ownership checks.
- Submission to one reviewer, approval/rejection, and paginated history.
- Atomic state/history transactions, stale-version conflicts, and concurrent-decision tests.

See [API contracts and walkthrough](docs/API.md) and [interview practice](docs/INTERVIEW.md).
The local application is connected to its dedicated PostgreSQL instance on `127.0.0.1:5433` using
the Windows-encrypted local configuration. The original server on port 5432 is unchanged.
Automated verification continues to use a separate disposable test database.

Current verification on 2026-12-02: `clean verify -Pwith-ui` succeeded against PostgreSQL 18.4.
All 88 backend tests and eight React tests passed, including author registration and automatic sign-in. The React production build succeeded, and the
executable JAR includes its static assets. Desktop and phone layouts were inspected in the browser.
The temporary PostgreSQL instance and preview server were stopped after verification.

## Agreed workflow

```text
DRAFT -> IN_REVIEW -> APPROVED
                  -> REJECTED
```

An AUTHOR owns a text document and may edit it only while it is a draft. Submission assigns one
REVIEWER and freezes the content. The assigned reviewer approves or rejects it; rejection requires
a reason. Terminal states cannot be edited or resubmitted in the first version.

## Database and mapping decisions

- `app_users` stores identity records and an encoded password. A delegating PasswordEncoder writes
  salted BCrypt hashes prefixed with `{bcrypt}`. Raw passwords are never stored in the database.
- `documents` stores current state. `approval_events` stores submission and decision history.
- Flyway creates tables and constraints. Hibernate uses `ddl-auto=validate` to check mappings,
  rather than silently changing the schema. Do not edit applied migrations; add a new version.
- `V1` creates the existing Department table; `V2` adds the approval tables and indexes.
  Start with a new, empty database. An existing populated schema needs a separate migration plan.
- Roles, statuses, and actions use string enum mappings plus database CHECK constraints.
- Foreign keys protect references; referenced rows cannot be deleted while in use. Relationships
  are lazy and have no cascading deletes. Avoid bidirectional collections until a query needs them.
- Java `Instant` maps to PostgreSQL `timestamptz`; it represents an instant, not a local wall time.
- `@Version` detects concurrent document writes. Requests also carry the last returned version to
  reject stale edits. Both a failed request-version check and an optimistic-lock failure return 409.
- History has no setters or repository delete/update methods, and Hibernate marks it immutable.
  This protects ordinary ORM use, not privileged direct SQL. It is not a tamper-proof audit store.
- Row constraints verify valid shapes, such as an IN_REVIEW document requiring a reviewer.
  Services and domain methods enforce transitions, actor roles, and atomic state/history writes.
- `open-in-view=false` keeps database access inside service transactions. Services map
  entities to DTOs before leaving that transaction.

## Run the application

Prerequisites: Java 21 or later, PostgreSQL, and a new database owned by the application user.
Maven Wrapper is included. Never commit database credentials.

Set these environment variables in PowerShell, supplying your own credentials:

```powershell
$env:DB_URL = 'jdbc:postgresql://localhost:5432/document_approval'
$env:DB_USERNAME = 'document_app'
$env:DB_PASSWORD = '<your-local-password>'
.\mvnw.cmd spring-boot:run
```

Flyway runs automatically at startup. API requests, including the Department endpoints, require
authentication except the CSRF bootstrap and registration. The UI shell/assets are public. Public
registration creates author accounts; there is no separate login endpoint because HTTP Basic authenticates
each request independently. The default profile does not create accounts.

## Try Phase 2 locally

In addition to the database settings above, explicitly enable development account creation:

```powershell
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:DEV_AUTHOR_PASSWORD = '<choose-an-author-password>'
$env:DEV_REVIEWER_PASSWORD = '<choose-a-reviewer-password>'
.\mvnw.cmd spring-boot:run
```

Choose passwords with at least 12 characters and at most 72 UTF-8 bytes. The seeder creates
`author@example.com` with AUTHOR role and `reviewer@example.com` with REVIEWER role. It only runs
in `dev` when `test` is inactive. Both password variables are required. Restarting preserves existing
passwords; changing an environment variable does not reset an existing account. A role mismatch
causes startup to fail instead of silently changing privileges. Password reset is outside this phase.

From another PowerShell terminal, this command prompts for the author's password:

```powershell
curl.exe -i --user author@example.com http://localhost:8080/api/v1/me
```

Expected response (the ID varies):

```json
{"id":1,"email":"author@example.com","displayName":"Development Author","role":"AUTHOR"}
```

Omitting credentials or supplying an incorrect password returns `401` with a Basic challenge and a
generic `application/problem+json` body. An authenticated caller with the wrong role gets `403`.
These errors are handled in the security filter chain, before controller advice can handle them.

Role rules reserve document creation/editing/submission for AUTHOR and decisions for REVIEWER.
All role tests exercise the real document controllers. Services additionally enforce ownership and
reviewer assignment. Inaccessible documents return 404, and list queries only return visible records.

## Understand the request flow

```text
Client sends Authorization: Basic <base64(username:password)>
  -> Spring Security reads credentials
  -> DatabaseUserDetailsService calls UserService to find the normalized email
  -> PasswordEncoder verifies the supplied password against the stored hash
  -> CurrentUser holds the authenticated ID and ROLE_AUTHOR / ROLE_REVIEWER
  -> SecurityConfig checks the HTTP method, path, and role
  -> IdentityController returns a public DTO for /api/v1/me
```

Document requests continue from the filter chain into DocumentController -> DocumentService ->
domain methods/repositories. Each write is transactional. Read DTOs are mapped before the transaction ends.

Authentication answers "Who are you?" Authorization answers "May you do this?" The database stores
the hash used for verification; it does not decrypt a password during login. A random salt means
encoding the same password twice produces different hashes, so verification uses `matches`.

The API creates no login session. Send credentials on every request; a successful request does not
authenticate a later request without credentials. Basic credentials are Base64 encoded, not encrypted:
use HTTPS when going beyond local development. BCrypt verification on each request is acceptable
for this small project; it has a CPU cost to discuss when comparing sessions or token authentication.

CSRF protection is enabled for browser and non-browser clients. `GET /api/v1/csrf` returns the token
and header name while setting a matching HttpOnly, SameSite=Strict cookie. React obtains a token before
each mutation. Statelessness alone does not eliminate CSRF. During development Vite proxies API calls;
in the combined JAR, Spring Boot serves the UI and API from one origin. No broad CORS access is enabled.

References: [Spring Security HTTP Basic](https://docs.spring.io/spring-security/reference/servlet/authentication/passwords/basic.html),
[password storage](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html),
and [CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html).

## Run tests

On this Windows machine, PostgreSQL 18 binaries are installed. This helper initializes a separate
temporary cluster, binds it to `127.0.0.1:55432`, generates a random password, creates a disposable
test database, runs `mvnw clean test`, and stops the cluster in a `finally` block:

```powershell
.\scripts\test-with-local-postgres.ps1
```

To run the full suite and build the executable JAR:

```powershell
.\scripts\test-with-local-postgres.ps1 -MavenPhase verify
```

The JAR is written to `target/module1-Api-0.0.1-SNAPSHOT.jar`. After configuring the application
database and account environment variables, it can be launched with:

```powershell
java -jar target/module1-Api-0.0.1-SNAPSHOT.jar
```

Override `-PostgresBin` or `-Port` if necessary. The helper prints its temporary directory and keeps
database files and server logs there for diagnosis; it deletes the temporary plaintext password file.
It restores any previous process environment variables. It does not use your application database.

Alternatively, supply a dedicated disposable PostgreSQL database:

```powershell
$env:TEST_DB_URL = 'jdbc:postgresql://localhost:5432/document_approval_test'
$env:TEST_DB_USERNAME = '<test-database-owner>'
$env:TEST_DB_PASSWORD = '<test-database-password>'
.\mvnw.cmd clean test
```

Database integration test classes explicitly activate the `test` profile. Missing test database settings cause failure
rather than falling back to the application database. Tests roll back their data changes; Flyway's
schema migrations remain. Use an empty database dedicated to tests.

## Review checkpoints

0. Schema, API contracts, package structure, and workflow — approved.
1. Persistence foundation — approved.
2. Identity and access — complete, 43 tests passed at this checkpoint.
3. Draft management — complete, 56 tests passed at this checkpoint.
4. Submission — complete, 60 tests passed at this checkpoint.
5. Decisions — complete, 76 tests passed at this checkpoint.
6. Interview preparation — complete, 77 tests passed and executable JAR built.

The user approved completing Phases 3–6 together. Five interview questions for each of those phases
are in `docs/INTERVIEW.md`. No regular application database credentials were used for these tests.
