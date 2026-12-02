# Document Approval API

Base URL: `http://localhost:8080/api/v1` for local development. Authentication: HTTP Basic on every
request. Database connection setup is in the README and can be done after reviewing the code.
Use HTTPS beyond local development. Public registration creates AUTHOR accounts. There are no
access-token, attachment, or delete endpoints.

Browser support adds an unauthenticated **CSRF token** endpoint, not a login/access-token endpoint.
Before any mutation, call `GET /csrf`, keep the response cookie, and send the response's `token` in its
`headerName` header on the mutation. By default the names are `XSRF-TOKEN` (cookie) and `X-XSRF-TOKEN`
(header). Fetch a fresh token before mutations, especially after changing authenticated identities.
The React client handles this. Missing/incorrect CSRF returns 403 before business rules execute.

## Contracts

| Method | Path | Body | Success | Caller |
|---|---|---|---|---|
| GET | `/me` | None | 200 identity | Any authenticated user |
| GET | `/csrf` | None | 200 token + matching cookie, Cache-Control: no-store | Public |
| GET | `/reviewers` | None | 200 array of id, displayName, email | AUTHOR |
| POST | `/auth/register` | displayName, email, password | 201 public identity + Location | Public, with CSRF |
| POST | `/documents` | title, content | 201 document + Location | AUTHOR |
| GET | `/documents/{id}` | None | 200 document | Owner or assigned reviewer |
| GET | `/documents?status=DRAFT&page=0&size=20` | None | 200 page | Caller sees accessible documents only |
| PUT | `/documents/{id}` | title, content, version | 200 document | Owner, DRAFT only |
| POST | `/documents/{id}/submit` | reviewerId, version | 200 document | Owner, DRAFT only |
| POST | `/documents/{id}/decision` | decision, comment, version | 200 document | Assigned REVIEWER, IN_REVIEW only |
| GET | `/documents/{id}/history?page=0&size=20` | None | 200 event page | Owner or assigned reviewer |

Title: nonblank, maximum 200 characters. Content: nonblank, maximum 50,000 characters.
Version: required nonnegative integer on every mutation of an existing document.
Decision: `APPROVED` or `REJECTED`. Comment: maximum 2,000 characters; required and nonblank for rejection.
Reviewer ID: required positive integer identifying a different user with REVIEWER role.

Pages are zero-based; size is 1–100. Status filter is optional and accepts `DRAFT`, `IN_REVIEW`,
`APPROVED`, or `REJECTED`. Documents sort by creation timestamp descending, then ID descending.
History sorts by timestamp ascending, then ID ascending. No caller-controlled sort is exposed.

Registration accepts a nonblank name of at most 100 characters, a valid email of at most 254 characters,
and a password with at least 12 characters and at most 72 UTF-8 bytes. Name/email are trimmed and email
is lowercased. Passwords are never trimmed. Duplicate normalized email returns `409` with code
`EMAIL_ALREADY_REGISTERED`; the existing password and role are unchanged. Only the public identity
is returned, never a password/hash. The client then authenticates with HTTP Basic. No email verification
or password-reset flow is implemented. A caller-supplied role cannot grant REVIEWER permissions.

```json
{"items":[],"page":0,"size":20,"totalElements":0,"totalPages":0}
```

## Walk through an approval

1. Authenticate as the reviewer and call `GET /me` to discover their ID. For this example it is `2`.
2. Authenticate as the author and create a draft with `POST /documents`:

```json
{"title":"Travel policy","content":"Proposed travel policy text"}
```

Response: `201 Created`, `Location: /api/v1/documents/42`, and:

```json
{
  "id":42,
  "title":"Travel policy",
  "content":"Proposed travel policy text",
  "status":"DRAFT",
  "ownerId":1,
  "reviewerId":null,
  "version":0,
  "createdAt":"2026-11-19T10:00:00Z",
  "updatedAt":"2026-11-19T10:00:00Z",
  "submittedAt":null,
  "decidedAt":null
}
```

IDs and timestamps above are illustrative. Owner, status, timestamps, and initial version are assigned
by the server. Request DTOs do not expose entity setters, so extra owner/status fields cannot alter them.

3. Optionally edit with `PUT /documents/42`:

```json
{"title":"Updated travel policy","content":"Updated text","version":0}
```

Response: updated document, version `1`.

4. Submit with `POST /documents/42/submit`:

```json
{"reviewerId":2,"version":1}
```

Response: `IN_REVIEW`, version `2`, a submission timestamp, and reviewer ID `2`.
Content and reviewer assignment are now frozen. History contains one SUBMITTED event.

5. Authenticate as the assigned reviewer and call `POST /documents/42/decision`:

```json
{"decision":"APPROVED","comment":"Ready to publish","version":2}
```

Response: `APPROVED`, version `3`, and a decision timestamp. For rejection instead use:

```json
{"decision":"REJECTED","comment":"Please clarify reimbursement limits","version":2}
```

Choose one decision. Approved and rejected documents are terminal. Retrying a stale version conflicts;
the API does not automatically repeat a command or create a second history event.

6. Either participant can call `GET /documents/42/history`. The two entries show SUBMITTED followed
by APPROVED or REJECTED, including actor IDs, from/to status, comments, and timestamps.

## Errors

The document and identity APIs use `application/problem+json`:

```json
{
  "type":"about:blank",
  "title":"Conflict",
  "status":409,
  "detail":"Document changed; fetch it again before retrying",
  "instance":"/api/v1/documents/42",
  "code":"VERSION_CONFLICT"
}
```

| Status | Meaning |
|---|---|
| 400 | Validation failure, malformed JSON, invalid enum, invalid reviewer, or invalid pagination |
| 401 | Missing or invalid credentials; includes WWW-Authenticate |
| 403 | Caller role cannot perform the operation, or CSRF token is missing/invalid |
| 404 | Document is absent or not visible to the caller |
| 409 | Stale version, concurrent write, or invalid lifecycle transition |

Field validation also returns `errors: [{"field":"title","message":"must not be blank"}]`.
Unsupported methods/content types receive 405/415 on mapped document routes. Unexpected failures
return a generic 500 and are logged server-side. The pre-existing Department exercise retains its
original response format; it now requires authentication.

After a 409, fetch the document again and decide whether the operation still makes sense. Do not
blindly retry with the new version: another reviewer may already have completed the workflow.

## Transaction boundaries

Each write service method is transactional. A transition changes the managed Document and inserts
an ApprovalEvent in that same transaction. An explicit flush obtains the updated version before the
response is mapped. The transaction commits before control returns to the controller.

JPA updates versioned documents using both ID and the previously read version. If two transactions
read the same version, one can commit and the other fails. Its history insertion rolls back too.
An explicit request-version check also catches callers that submit data read before the transaction
started. Both checks are needed: checking the request version alone has a race window.

Read services scope queries to the authenticated user and map DTOs inside transactions because
Open Session in View is disabled. History is application-append-only, not a tamper-proof audit store.
