# Implementation walkthrough and interview practice

Read in this order: SecurityConfig -> DocumentController -> DocumentService -> Document ->
DocumentRepository -> V2 migration -> DocumentApiTests -> DocumentTransactionTests.

## Phase 3 — drafts

1. Why do request DTOs omit owner ID, status, and timestamps?
2. How does the API avoid exposing another author's documents through GET or list requests?
3. Why does a draft update require both a client-supplied version and JPA `@Version`?
4. Why map entities to DTOs inside the service transaction with Open Session in View disabled?
5. Why use a stable timestamp-plus-ID ordering and limit page size?

Answer checkpoints: avoid mass assignment; enforce visibility in both single-item and list queries;
detect stale clients and races separately; keep lazy access within a transaction; bound query costs
and make ordering deterministic when timestamps tie. Offset pagination is simple but can shift as
records are inserted; cursor pagination is a possible extension, not required for this project.

Phase checkpoint: 56 tests passed after draft implementation.

## Phase 4 — submission

1. Which checks must run before a document can be submitted?
2. Why is a status change plus history insertion one transaction?
3. Which workflow rules can a CHECK constraint enforce, and which require service/domain logic?
4. Why should a submitted document's content and reviewer assignment be frozen?
5. What happens if a caller submits the same document twice?

Answer checkpoints: author role, ownership, current version, valid reviewer, and draft state;
all-or-nothing writes; database checks describe row shape but do not know the caller or previous
state; reviewers must decide on stable content; a replay returns a conflict and adds no extra event.

Phase checkpoint: 60 tests passed after submission implementation.

## Phase 5 — decisions and concurrency

1. Why is REVIEWER role insufficient to authorize a decision?
2. How does rejection validation work at both the HTTP and domain boundaries?
3. What SQL behavior does `@Version` rely on, and how is a failure translated to HTTP?
4. Why must the losing concurrent transaction's history entry roll back?
5. How does the concurrency test ensure two transactions really read the same version?

Answer checkpoints: only the assigned reviewer may decide; DTO validation gives useful client errors
and domain validation protects other entry points; the version participates in UPDATE's predicate,
and a zero-row update becomes an optimistic-lock failure/409; history must reflect committed state;
a barrier coordinates two independent PostgreSQL transactions, and futures have bounded waits.

Phase checkpoint: 76 tests passed, including the concurrent-decision and flushed-transaction rollback tests.

## Phase 6 — testing and tradeoffs

1. What does the real HTTP workflow test prove that MockMvc alone does not?
2. Why use PostgreSQL instead of H2 for migration and constraint tests?
3. How do rollback-based API tests differ from transaction tests with committed fixtures?
4. Why are a single application and database appropriate for this workflow?
5. What would you change to support resubmission or multiple sequential reviewers?

Answer checkpoints: real server/filter/HTTP serialization and commits across separate requests;
test the actual SQL dialect and constraints; rolled-back tests isolate data while separate committed
transactions are needed for cross-thread races; local transactions make the workflow straightforward;
new requirements need approval rounds or revision records and explicit transition rules rather than
simply making REJECTED editable. Do not introduce messaging or microservices without a need.

Final checkpoint: `clean verify` passed with 77 tests, no failures/errors/skips, and an executable JAR.
The additional HTTP test exercises a running server and committed changes across separate requests.

## A two-minute explanation

"I built a document approval REST API as a modular monolith. Authors create drafts and submit each
to one reviewer. The reviewer approves or rejects it, and rejection requires a reason. Security uses
database-backed HTTP Basic and BCrypt; authorization includes roles and resource ownership.
Flyway versions the PostgreSQL schema. Database constraints protect row integrity, while domain
methods enforce lifecycle transitions. Services commit state and history together. Optimistic locking
prevents competing decisions, and stale clients receive 409. Tests cover domain rules, HTTP contracts,
PostgreSQL constraints, transaction rollback, and concurrent decisions. I kept the scope to one
reviewer and terminal outcomes so the workflow remains small and explainable."

Be ready to explain each claim using its code or test. Basic authentication verifies a password every
request, so it has a BCrypt CPU cost and requires HTTPS beyond local development. Stateless Basic
does not make browser CSRF disappear. An immutable ORM mapping is not a tamper-proof audit log.

The later React extension now enables CSRF protection, supplies a cookie/token bootstrap endpoint,
and uses the same-origin API via a Vite proxy or combined JAR. Additional frontend questions and a
practical UI walkthrough are in `frontend/README.md`.
