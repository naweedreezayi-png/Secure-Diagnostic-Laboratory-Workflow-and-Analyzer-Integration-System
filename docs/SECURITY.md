# Security design, hardening log and attack test plan

Project: Secure Diagnostic Laboratory Workflow and Analyzer Integration System
(Kabul University - Information Systems Department)

This document supports the course's **attack -> rework -> report** phase. It
lists (1) what the application does to resist the current OWASP Top 10:2025
categories, (2) the weaknesses that are **still known and accepted**, and
(3) a concrete test plan with the result each test should produce.

> **Honesty note.** All code in this project was reviewed statically
> (imports, syntax, access-control paths) but the build environment used to
> write it had no Maven/internet, so the hardening below has **not** been
> verified by a live penetration test. Treat the "expected result" column in
> section 3 as a hypothesis to confirm during your attack phase - and record
> any test that behaves differently, because that is a finding for your report.

---

## 1. OWASP Top 10:2025 mapping

| OWASP 2025 | Risk | What this project does |
|---|---|---|
| **A01 Broken Access Control** (includes BOLA/IDOR) | Reading or changing another user's data by guessing ids or calling endpoints your role should not reach | Role checks (`@PreAuthorize`) on every sensitive service method. **Per-object ownership check** (`ResultAccessPolicy`) on PDF, FHIR and GraphQL result reads: a PATIENT sees only their own results, a CLINICIAN only results of orders they placed, lab staff see all. Denied access returns the same "not found" as a nonexistent id (no existence leak). Order identity (`orderingClinician`) comes from the authenticated session, not the request body (no impersonation). Live WebSocket topics restricted to lab staff, and **clients may not publish** to them (no forged live events). **The gRPC analyzer interface requires an API key** (`x-analyzer-key`), listens on localhost by default, validates every field and caps message size. A patient link on an order must be a real PATIENT account. |
| **A02 Security Misconfiguration** | Open consoles, verbose errors, default accounts, weak headers | H2 console **off by default** (when enabled for a local session it accepts only requests from the same machine); Spring's default random-password user removed; actuator beyond `/health` admin-only; GraphiQL disabled by default; error responses never include message/stack trace; strict CSP (`script-src 'self'` - no inline scripts/styles), HSTS, `Referrer-Policy`, `Permissions-Policy`, `X-Content-Type-Options`, `frame-ancestors 'self'`, `object-src 'none'`; Tomcat header/body/connection limits. Docker: PostgreSQL and Redis are **not published** to the host (only the app can reach them), Redis requires a password, Zipkin UI bound to localhost, container images pinned, `no-new-privileges` and `cap_drop: ALL` on the app. |
| **A03 Software Supply Chain Failures** | Compromised or malicious third-party code (e.g. a hijacked CDN script) | Dependencies pinned to exact versions; OWASP `dependency-check-maven` plugin included; frontend libraries pinned. **Open item:** the three frontend libraries load from a CDN until you run `scripts\vendor-frontend-libs.ps1`, which self-hosts them and removes the CDN from the CSP (see 2.1). |
| **A04 Cryptographic Failures** | Weak password storage, weak signing, plaintext transport | Passwords: salted BCrypt. JWT: HS256 with a >= 32-byte secret enforced at startup (the app refuses to start with a short secret). Result verify/release/correct actions carry RSA-2048 (SHA-256) digital signatures. HSTS enabled. **Open item:** TLS itself is not terminated by this app - run it behind HTTPS for any non-local use (2.2). |
| **A05 Injection** | SQL/command/script injection | All database access via JPA with bound parameters (no string-built queries). Request DTOs enforce **length limits and character allow-lists** on every free-text field. All dynamic text is HTML-escaped in the UI (`escapeHtml`) or inserted via `textContent`; strict CSP blocks inline script execution even if an escape were missed. JSON parser limits (depth 32, string 20 000 chars). GraphQL query **complexity** limit (stops alias-batching) and depth limit; introspection disabled. |
| **A06 Insecure Design** | Missing controls by design | Workflow enforced by a server-side state machine (no skipped stages); results invisible outside the lab until verified; verification and release are separate, signed, audited actions; corrections are append-only with mandatory reason. |
| **A07 Authentication Failures** | Brute force, credential stuffing, user enumeration | Login limited per (IP, username) **and** per username across all IPs; bounded-memory limiter; spoofable `X-Forwarded-For` ignored by default; identical error + equal BCrypt work for unknown user and wrong password (no timing-based username enumeration); exceeding the limit **locks out** the IP+username pair and the account for 5 minutes; **no default or published passwords** (random per account, or your `SEED_PASSWORD`; the legacy default is replaced automatically); **no default JWT secret** (random per run unless `JWT_SECRET` is set); 30-min access tokens; **logout revokes tokens server-side**; refresh tokens are **single-use (rotation)** and re-use revokes all of that user's sessions; unauthenticated requests get a proper `401`. |
| **A08 Software or Data Integrity Failures** | Tampered data/tokens, unsafe deserialization | JWTs are signed and verified (algorithm pinned to the HMAC key; `alg=none`/forged tokens rejected); access vs refresh tokens are not interchangeable; Redis cache uses JSON with an **allow-listed** polymorphic type validator (not allow-all); audit log is append-only; result versions are immutable. |
| **A09 Security Logging & Alerting Failures** | No evidence of an attack | Every sensitive action (allowed **or denied**) is written to an append-only audit log with the trace id; blocked IDOR probes, failed/blocked logins, refresh-token reuse and rejected gRPC calls are logged as `SECURITY ...` warnings (usernames sanitized against log injection), and login success/failure/logout are written to the audit log; QC failures and SLA breaches raise live notifications to lab staff. **Open item:** no external alerting (email/SIEM) - alerts are in-app and in the log only. |
| **A10 Mishandling of Exceptional Conditions** | Failing open, leaking internals, crashing on odd input | Global handler: malformed JSON, bad types, validation errors, wrong HTTP method -> clean 4xx with generic text; **catch-all returns a generic 500** and logs the real cause server-side only; request-size, JSON-depth and rate limits make oversized/flood input fail fast instead of exhausting the server. Authorization failures always deny (fail closed). |

---

## 2. Known weaknesses and accepted limitations

State these honestly in your report - a documented, understood limitation is
better than a hidden one.

### 2.1 CDN-hosted frontend libraries (A03)
Until you run the self-hosting script, Chart.js / SockJS / STOMP are fetched
from `cdn.jsdelivr.net` at pinned versions. A compromise of that CDN would
let an attacker run script in your users' browsers. **Fix:**
`powershell -ExecutionPolicy Bypass -File scripts\vendor-frontend-libs.ps1`
(needs internet once; also prints SHA-384 SRI hashes for your report).

### 2.2 No TLS in the built-in server (A04)
The demo runs on plain HTTP. Bearer tokens and passwords would be readable
on the network. For any real use put a TLS-terminating reverse proxy in front
(then set `app.trust-forwarded-headers: true` **only** because that proxy
overwrites `X-Forwarded-For`), or configure `server.ssl.*`.

### 2.3 Tokens live in `sessionStorage` (A07/A05)
JavaScript can read them, so an XSS bug would expose them. Mitigations in
place: escaping everywhere, strict CSP, `sessionStorage` (cleared when the
tab closes) rather than `localStorage`. The alternative (HttpOnly cookies)
needs CSRF protection and was judged out of scope.

### 2.4 Stateless JWTs cannot be revoked early
A stolen access token is valid until it expires (30 min); a refresh token for
7 days. Fix would be a server-side token allow/deny list (e.g. in Redis).

### 2.5 Rate limiting is per instance, in memory
Fine for one server. Behind several instances, move the counters to Redis.

### 2.6 Demo credentials
There is no published password or default secret any more (random values are
generated and shown once). Still: the demo accounts exist so the instructor
can run the demo - remove or re-password them before exposing the system, and
treat `data/initial-credentials.txt` as sensitive (delete it after use).

### 2.7 In-process signing key
The RSA signing key is generated at startup and lost on restart, so
signatures made before a restart cannot be re-verified by the new process.
A real deployment would load a persistent key from an HSM/secret manager.

### 2.8 H2 file database is not hardened storage
Data is persisted in `./data/labdb.mv.db` **unencrypted**. Anyone with
filesystem access can read it. Use the `docker` profile (PostgreSQL) with
disk encryption and least-privilege credentials for anything real.

---

### 2.9 Analyzer simulator endpoint (demo helper)

`POST /api/v1/analyzer-simulator/results` lets a `LAB_TECHNICIAN` or `ADMINISTRATOR` send a result as if an
analyzer had sent it, so the demo needs no `grpcurl`. It is not a bypass: it calls the same
`ResultIngestionService` as the gRPC service (state machine, QC rules), uses the same field rules, is
audited (`SIMULATE_ANALYZER_RESULT`), and always uses the analyzer id `SIMULATOR-1`. It does not need the
analyzer API key, because it is protected by the user's JWT and role instead. Turn it off outside a demo with
`APP_ANALYZER_SIMULATOR_ENABLED=false`.

### 2.10 Public patient registration

`POST /api/v1/auth/register` is open to anyone by design (patients register themselves on the login page).
Mitigations: the request has no role field and the server always creates a `PATIENT`; a patient can only read
results of orders linked to their own username (object-level check); 12+ character passwords stored as BCrypt;
at most 5 registrations per hour per IP (`app.registration.max-per-hour`); every registration is audited
(`REGISTER_PATIENT`). Remaining risk: the rate limit is per instance and in memory, and a registration reveals
whether a username is taken. Attack-plan idea: try to register with a `role` field in the JSON and confirm it is
ignored, then register 6 times from one IP and confirm the 6th gets HTTP 429.

### 2.11 Administrator user management

`/api/v1/admin/users` (list, create, update, delete) is `ADMINISTRATOR` only and audited
(`CREATE_USER`, `UPDATE_USER`, `DELETE_USER`). An administrator cannot delete, disable or demote their own
account, and the last enabled administrator can never be removed. Any change or deletion revokes all tokens of that
user immediately. Responses never contain password hashes. `POST /api/v1/account/password` lets every user change
their own password (current password required, all tokens revoked afterwards).

### 2.13 Separation of duties and rejection

`VerificationService.release` refuses to release a result that the same user verified (HTTP 400,
"Separation of duties"), so two people are needed for every released result. A verifier can also reject a
pending result (`POST /api/v1/results/{id}/reject`, reason required) and send a QC-failed result back for analysis
(`POST /api/v1/results/{id}/requeue`); both are signed-in, audited actions (`REJECT_RESULT`, `REQUEUE_RESULT`).
Attack-plan idea: verify a result and try to release it with the same token and confirm it is refused. Remaining risk:
the rule compares usernames only, so one person holding two accounts can bypass it.

### 2.12 Optional HTTPS profile

`SPRING_PROFILES_ACTIVE=https` turns on TLS for the web server (see `application-https.yml` and
`scripts/make-dev-certificate.ps1`). It is off by default, and it does not cover the gRPC analyzer port.

## 3. Attack test plan (for your attack phase)

Start the app, log in as the demo users, then try each test. Record the real
result next to the expected one. (Windows PowerShell examples; replace the
tokens/ids with real values.)

```powershell
# Helper: log in and capture a token
function Login($u, $p) {
  (Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/auth/login `
    -ContentType 'application/json' -Body (@{username=$u;password=$p} | ConvertTo-Json)).accessToken
}
# use the passwords printed at first start (or your SEED_PASSWORD)
$patient   = Login 'patient1'   '<patient1 password>'
$clinician = Login 'clinician1' '<clinician1 password>'
$verifier  = Login 'verifier1'  '<verifier1 password>'
```

| # | Attack | How | Expected result |
|---|---|---|---|
| 1 | **IDOR / BOLA** - read someone else's result | As `patient1`, request `GET /api/v1/results/1/report.pdf`, `/fhir` and `/history` for ids that are not yours (header `Authorization: Bearer $patient`) | `404` for every result not linked to patient1; the server log shows a "Blocked access attempt ... possible IDOR probe" warning |
| 2 | **Broken function-level access** | As `clinician1`, `POST /api/v1/results/1/verify`; as `patient1`, `GET /api/v1/audit` | `403` for both |
| 3 | **Impersonation via request body** | As `clinician1`, `POST /api/v1/orders` with `"orderingClinician":"someone-else"` | Order is stored under `clinician1` (field ignored) |
| 4 | **Unauthenticated access** | Call any `/api/v1/...` endpoint with no token, with garbage token, and with an expired token | `401` JSON `{"message":"Authentication required."}` |
| 5 | **JWT forgery** | Edit the payload of a valid token (`role` -> `ADMINISTRATOR`) without re-signing; also try `alg: none` | `401` - signature check fails |
| 6 | **Refresh/access confusion** | Send a *refresh* token as `Authorization: Bearer` | `401` |
| 7 | **Brute force** | 10 wrong logins for `admin1` in a minute | `401` x5, then `429`; also `429` if the same username is attacked from many IPs (4x threshold) |
| 8 | **User enumeration** | Compare responses/timing for an unknown user vs. a known user with a wrong password | Identical message and (approximately) identical timing |
| 9 | **SQL injection** | Username `' OR '1'='1`; testCode `GLU'; DROP TABLE users;--` | Login `401` / validation `400`; no database effect |
| 10 | **Stored XSS** | Place an order with patientReference `<script>alert(1)</script>` or `<img src=x onerror=alert(1)>` | `400 Validation failed - patientReference: ...illegal characters`. (Also verify the UI shows such text inertly if it ever got stored.) |
| 11 | **JSON bomb / oversize** | POST a body nested 1000 levels deep, or a 5 MB string | Fast `400`, server stays responsive |
| 12 | **Request flood (DoS)** | > 300 requests/minute from one client to `/api/...` | `429` with `Retry-After`; other clients unaffected |
| 13 | **Workflow bypass** | Scan a specimen straight to `RECEIVED`; release a result that was never verified | `409` conflict; no state change |
| 14 | **Correction without reason / on unreleased result** | `POST .../correct` with empty reason | `400` validation error |
| 15 | **GraphQL abuse** | Query nested deeper than 10 levels; query pending (unverified) results by id/barcode | Depth query rejected; pending results return `null`/empty |
| 16 | **Information leakage** | Trigger errors (bad JSON, wrong method, unknown path) and inspect the body and headers | Generic messages only; no stack trace, class names, SQL, or `Server` version |
| 17 | **Header/misconfig scan** | Run a scanner (OWASP ZAP baseline) against `http://localhost:8080` | CSP/HSTS/Referrer-Policy/Permissions-Policy present; no `unsafe-inline`; findings limited to the accepted items in section 2 |
| 18 | **Exposed consoles** | Browse `/h2-console`, `/actuator/env`, `/actuator/metrics`, `/graphiql` | H2 console: off (`403`/`404`), or reachable from localhost only if you enabled it; actuator: `401`/`403` unless admin; GraphiQL off by default |
| 19 | **Dependency CVEs** | `mvn org.owasp:dependency-check-maven:check` | Report generated; triage and document any findings |
| 20 | **Availability under attack** | Run tests 7, 11, 12 together | Application keeps serving a normal user's requests |
| 21 | **Default credentials** | Try `admin1` / `Password123!` and other obvious passwords | `401` - the old default no longer exists |
| 22 | **JWT forged with the old public secret** | Sign a token with the former default secret `change-this-development-only-secret-key-please-32bytes-min` | `401` - that secret is not in use (and is refused if set) |
| 23 | **Token reuse after logout** | Log in, `POST /api/v1/auth/logout` with the token, then call any API with the same token | `401` |
| 24 | **Refresh-token replay** | Use one refresh token twice | 2nd use `401`, and every session of that user is revoked (log shows `refresh-token reuse detected`) |
| 25 | **Unauthenticated gRPC** | `grpcurl` `SubmitResult` without the `x-analyzer-key` header, then with a wrong key | `UNAUTHENTICATED`; log shows `gRPC call rejected` |
| 26 | **gRPC input abuse** | With a valid key, send `result_value: "abc"`, a 10 000-char barcode, or `unit: "<script>"` | `accepted: false` with a "Rejected: ..." message |
| 27 | **Forged live events** | With a STOMP client logged in as any user, `SEND` a frame to `/topic/notifications` | Connection refused/closed; nothing reaches other dashboards |
| 28 | **Lockout persistence** | 6 wrong logins for one account, then the correct password immediately | `429` (locked 5 minutes) even with the correct password |
| 29 | **GraphQL alias batching / introspection** | One query with 50 aliased `result(id:...)` fields; a `{ __schema { types { name } } }` query | Complexity error; introspection rejected |
| 30 | **Order spoofing** | As a clinician, place an order with `patientUsername` of a non-patient or non-existent account | `400` |

### Suggested report structure
1. Scope and tools (ZAP, Burp Community, curl/PowerShell, dependency-check).
2. For each test: payload, observed response, pass/fail, evidence.
3. Findings you discovered **beyond** this list (there will be some - that is
   the point of the exercise).
4. For each finding: fix applied in the "re-work" phase and re-test result.
5. Residual risk (start from section 2 above).
