# Secure Diagnostic Laboratory Workflow and Analyzer Integration System (v2)

Course project - Kabul University, Faculty of Computer Science, Information
Systems Department (Group: Naweed Rezayi & Mohammad Amir Mohaqiq).
Implements the accompanying **SRS (IEEE 830 format)** for this project,
plus a set of advanced enhancements described below.

A Java / Spring Boot backend, secured with JWT and RSA-signed actions, that
controls laboratory orders and specimens from collection to verified
release, integrates automated analyzer results over gRPC, pushes live
updates over WebSocket, and exposes a secure REST + GraphQL API - together
with a small multilingual web dashboard, PDF reports, analytics, and a
patient portal.

## What's new in v3 (security hardening + design)

| Area | What changed |
|---|---|
| **Database** | Default database is now **file-based H2** (`./data/labdb.mv.db`) so data **survives restarts** (previously in-memory, lost on every stop). PostgreSQL via the `docker` profile. |
| **Access control** | Closed an IDOR/BOLA hole: PDF, FHIR and GraphQL result reads now enforce **per-object ownership** (`ResultAccessPolicy`). Order identity comes from the session, not the request body. |
| **Authentication** | Per-IP *and* per-username login limits; `X-Forwarded-For` spoofing ignored; no timing/enumeration leak; expired/missing tokens now return `401` so the UI can refresh the session. |
| **Hardening** | Strict CSP (no `unsafe-inline`), `Referrer-Policy`, `Permissions-Policy`, general API rate limit, JSON/request-size limits, strict DTO validation (length + character allow-lists), catch-all error handler with no information leakage, H2 console off by default, actuator admin-only, Redis cache allow-listed deserialization. |
| **Design** | New blue design system with **light and dark mode** (follows the OS setting, manual toggle, remembered), responsive layout, accessible focus states. |
| **Docs** | `docs/SECURITY.md` (OWASP 2025 mapping, accepted risks, 20-test attack plan) and the **SRS** (`docs/SRS_Secure_Diagnostic_Lab_System.pdf` / `.docx`). |

## If it says "Port 8082 was already in use"

An older copy of the application is still running (another terminal, IntelliJ's
Run window, or a previous run that did not close). Stop it first:

- In the terminal where it runs press `Ctrl+C`; in IntelliJ press the red **Stop** square; or
- run `powershell -ExecutionPolicy Bypass -File scripts\free-ports.ps1` (stops old Java
  processes holding ports 8082/6565), or manually:
  `netstat -ano | findstr :8082` then `taskkill /PID <number> /F`.

Or keep the old one and start this one on a different port:
`mvn spring-boot:run "-Dspring-boot.run.arguments=--server.port=8083"`.

## Choosing a database

| Option | When to use | How |
|---|---|---|
| **H2 file database** (default) | Course demo, zero setup. Data survives restarts (`./data/labdb.mv.db`). | `mvn spring-boot:run` |
| **PostgreSQL, local install** | A real database server, no Docker. | Create the DB once (SQL below), then run with the `postgres` profile. |
| **PostgreSQL + Redis + Zipkin via Docker** | Full stack in one command. | `docker compose up --build` |

Local PostgreSQL (psql as the `postgres` user):

```sql
CREATE USER labuser WITH PASSWORD 'labpassword';
CREATE DATABASE labdb OWNER labuser;
```

```
mvn spring-boot:run "-Dspring-boot.run.profiles=postgres"
```

In IntelliJ: Run > Edit Configurations > the Spring Boot configuration >
*Active profiles* = `postgres`. Tables are created automatically on first
start. Override the connection with `DB_HOST`, `DB_PORT`, `DB_NAME`,
`DB_USERNAME`, `DB_PASSWORD` if yours differs.

## What's new in v2

The first version covered the SRS's core workflow. This version adds:

| Area | What was added |
|---|---|
| **Auth** | JWT access/refresh tokens (replacing HTTP Basic) + login rate limiting |
| **Frontend** | A framework-free HTML/CSS/JS dashboard (`src/main/resources/static/`), role-aware navigation, Dari/Pashto/English switcher |
| **Live updates** | WebSocket (STOMP over SockJS) push for specimen scans, result state changes, and notifications |
| **Performance** | Redis-backed caching (analytics), pagination on audit log/results, PostgreSQL support |
| **Deployment** | `Dockerfile` + `docker-compose.yml` (app + Postgres + Redis + Zipkin) |
| **Reporting** | On-demand PDF report per result (Apache PDFBox) |
| **Analytics** | Turnaround time, QC failure rate, per-analyzer workload, queue depths |
| **Reliability** | Scheduled SLA-breach monitor -> `Notification` records, pushed live |
| **Non-repudiation** | RSA-signed verify/release/correct actions |
| **Interoperability** | Simplified FHIR R4 `Observation` export per result |
| **Patient access** | New `PATIENT` role + read-only portal (own released results only) |
| **QC** | Added a statistical (z-score) outlier rule alongside RANGE/DELTA |
| **Security hardening** | CSP/HSTS headers, CORS config, OWASP dependency-check plugin |

## Tech stack

| Concern | Technology |
|---|---|
| Language / framework | Java 21, Spring Boot 3.3.13 |
| Auth | JWT (jjwt), Spring Security, BCrypt, RSA signatures |
| Write API | Spring Web (secure REST) |
| Read API | Spring for GraphQL |
| Live updates | Spring WebSocket (STOMP/SockJS) |
| Analyzer integration | gRPC (`net.devh` Spring Boot starter) |
| Persistence | Spring Data JPA + H2 (default) or PostgreSQL (`docker` profile) |
| Caching | Spring Cache - simple in-memory (default) or Redis (`docker` profile) |
| Reporting | Apache PDFBox |
| Distributed tracing | Micrometer Tracing (Brave) -> Zipkin |
| Frontend | Vanilla HTML/CSS/JS + Chart.js + SockJS/STOMP (all via CDN, no build step) |
| Build | Maven |

## Project layout

```
src/main/java/com/kabul/labworkflow/
  domain/       JPA entities + WorkflowState / Role enums
  repository/   Spring Data repositories
  service/      Business logic (one area per SRS feature / enhancement)
  security/     JWT, rate limiting, RSA signatures, audit AOP
  websocket/    STOMP config + live event publisher
  web/          REST controllers + request DTOs
  graphql/      Read-only GraphQL result controller
  grpc/         gRPC AnalyzerService implementation
  config/       DataSeeder (demo data), GraphQL query-depth limit
  exception/    Domain exceptions + global REST error handling
src/main/proto/analyzer.proto        gRPC contract for analyzer integration
src/main/resources/
  graphql/schema.graphqls
  static/                            the dashboard (index.html, css/, js/)
  application.yml                    default profile (file-based H2, in-memory cache)
  application-docker.yml             docker profile (Postgres, Redis)
src/test/java/...                    Unit tests for the workflow state machine
Dockerfile, docker-compose.yml
```

## Running it

### Option A - plain Maven (matches the previous version's workflow)

Requires JDK 21 and Maven (internet access is needed the first time to
download dependencies and the `protoc`/`protoc-gen-grpc-java` binaries used
to generate the gRPC stubs from `analyzer.proto`).

```bash
mvn clean spring-boot:run
```

This uses a **persistent file-based H2 database** (stored in `./data/`,
so orders and results survive restarts) and the simple in-memory cache -
no external services required. Open **http://localhost:8082** for the
dashboard. To start from a clean database, stop the app and delete the
`data/` folder.

### Option B - Docker Compose (recommended for the full feature set)

```bash
docker compose up --build
```

Starts the app together with PostgreSQL, Redis, and Zipkin. Open:
- **http://localhost:8080** - the dashboard (Docker keeps port 8080; plain Maven uses 8082)
- **http://localhost:9411** - Zipkin trace UI
- The H2 web console is **disabled by default** (a classic attack surface).
  To look inside the database use IntelliJ's Database tool with URL
  `jdbc:h2:file:./data/labdb` (user `sa`, empty password).

## Demo accounts

Six accounts are created automatically on the first start (`DataSeeder`).
**There is no shared or published password any more.**

- By default every account gets its **own random 16-character password**,
  printed **once** in the console when the app first starts (look for the
  `DEMO ACCOUNTS` banner) and also saved to `data/initial-credentials.txt`.
  Note them down, then delete that file.
- Or choose one password for all demo accounts (12+ characters) by setting
  the environment variable `SEED_PASSWORD` before the first start. In
  IntelliJ: Run > Edit Configurations > *Environment variables*
  (`SEED_PASSWORD=YourLongPassword`).
- If your `data/` database was created by an older version, the old
  `Password123!` password is replaced automatically at startup and the new one
  is printed the same way.

| Username | Role |
|---|---|
| clinician1 | CLINICIAN |
| tech1 | LAB_TECHNICIAN |
| verifier1 | VERIFIER |
| admin1 | ADMINISTRATOR |
| auditor1 | SECURITY_AUDITOR |
| patient1 | PATIENT |

A demo test catalog entry (`GLU` - Blood Glucose) and three QC rules
(range, delta, and statistical) are also seeded.

To see the patient portal populated, place an order with
`patientUsername: "patient1"` (the dashboard's order form has this field),
then verify and release its result.

## Using the dashboard

Open http://localhost:8082, pick a language (top of the login card), and
log in with any demo account above. Each role sees only the navigation
items relevant to it (e.g. `tech1` sees "Specimen Scan", `verifier1` sees
"Results" with Verify/Release/Correct actions and PDF/FHIR links,
`patient1` sees "My Results"). A small live-connection indicator in the
header shows WebSocket status; toasts appear top-right for SLA/QC
notifications as they happen.

## Verification workflow in the dashboard

- **Separation of duties:** the user who verifies a result cannot release it. Verify as `verifier1`, release as
  `admin1` (the Release button is disabled for the verifier's own results).
- **Reject and re-analysis:** in **Results**, a verifier can **Reject** a result that is pending verification (a reason
  is required). Results that failed QC or were rejected appear in the **QC failed / rejected** tab, where
  **Send back for re-analysis** returns the specimen to `IN_ANALYSIS` so a new result can be sent (for example with
  the Analyzer simulator). The failed value and reason stay in the audit log.
- **Clinician results page:** a clinician opens **Results of my orders** to see the verified/released results of their own
  orders, with the PDF report and FHIR export.

## Users, registration and passwords

- **Patients register themselves:** on the login page press **New patient? Register**, choose a username and a
  password of at least 12 characters. The account always has the `PATIENT` role. The clinician must enter the same
  username as the order's patient username for the patient to see that order's released results.
- **Administrator user management:** log in as `admin1`, open **Users** to add a user, change a role, enable/disable
  an account, set a new password or delete a user. You cannot delete or demote your own account, and the last
  enabled administrator is protected.
- **Change your own password:** every role has **My account** in the menu; after a change you log in again.
- **HTTPS (optional):** run `scripts\make-dev-certificate.ps1`, then start with `SPRING_PROFILES_ACTIVE=https`
  (see `application-https.yml`).

## Analyzer simulator (demo without grpcurl)

Log in as `tech1` (or `admin1`), open **Specimen Scan**, and use the **Analyzer simulator** card: enter the
barcode of a specimen that is already `IN_ANALYSIS`, the test code (`GLU`), a numeric value and a unit, then
press **Send result**. The result goes through the same QC and state-machine rules as a real gRPC submission and
appears in the verifier's work list. It is audited and can be disabled with
`APP_ANALYZER_SIMULATOR_ENABLED=false` (see `docs/SECURITY.md` section 2.9).

## Automated tests

`mvn test` runs the unit tests in `src/test/java`: the workflow state machine and transition table, result
visibility (`ResultVisibilityPolicyTest`), and object-level access control against IDOR
(`ResultAccessPolicyTest`: a patient or clinician cannot read someone else's result), the user-management
safety rules (`UserAdminServiceTest`) and the registration limit (`RegistrationRateLimiterTest`).

## API walkthrough (curl examples)

```bash
# 1. Log in to get a JWT access + refresh token pair
curl -X POST http://localhost:8082/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"clinician1","password":"<its password from the console>"}'
# -> { "accessToken": "...", "refreshToken": "...", "role": "CLINICIAN" }
TOKEN="<paste accessToken here>"

# 2. Clinician places an order -> a specimen barcode is generated (REQ-4.2.1)
curl -X POST http://localhost:8082/api/v1/orders \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"patientReference":"PT-0001","orderingClinician":"Dr. Aziz","testCode":"GLU","patientUsername":"patient1"}'
# -> note the returned "barcode", e.g. SPX-ABCDEF1234

# 3. Lab technician scans the specimen through each custody stage (REQ-4.2.2)
#    (log in as tech1 first to get its token)
curl -X POST http://localhost:8082/api/v1/specimens/SPX-ABCDEF1234/scan \
  -H "Authorization: Bearer $TECH_TOKEN" -H "Content-Type: application/json" \
  -d '{"targetStage":"COLLECTED","location":"Ward A"}'
# ... repeat for IN_TRANSIT, RECEIVED, IN_ANALYSIS

# 4. (Analyzer) submit a result over gRPC. Every call must carry the analyzer
#    API key (printed at startup, or your ANALYZER_API_KEY) in the header
#    x-analyzer-key, otherwise it is refused (UNAUTHENTICATED):
#      grpcurl -plaintext -H "x-analyzer-key: <key>" -import-path src/main/proto \
#        -proto analyzer.proto -d @ localhost:6565 \
#        labworkflow.analyzer.v1.AnalyzerService/SubmitResult < result.json

# 5. Verifier verifies and releases the result (REQ-4.5.*), each action
#    digitally signed (RSA-SHA256) for non-repudiation
curl -X POST http://localhost:8082/api/v1/results/1/verify -H "Authorization: Bearer $VERIFIER_TOKEN"
# Separation of duties: release must be done by a DIFFERENT user than the one who verified (log in as admin1)
curl -X POST http://localhost:8082/api/v1/results/1/release -H "Authorization: Bearer $ADMIN_TOKEN"

# 6. Download the PDF report or the simplified FHIR Observation
curl -H "Authorization: Bearer $TOKEN" http://localhost:8082/api/v1/results/1/report.pdf -o report.pdf
curl -H "Authorization: Bearer $TOKEN" http://localhost:8082/api/v1/results/1/fhir

# 7. Anyone authenticated can now read the released result via GraphQL
curl -X POST http://localhost:8082/graphql \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"query":"{ resultsByOrder(orderNumber: \"ORD-XXXXXXXX\") { value status amended } }"}'

# 8. Correct a released result, preserving history (REQ-4.6.*)
curl -X POST http://localhost:8082/api/v1/results/1/correct \
  -H "Authorization: Bearer $VERIFIER_TOKEN" -H "Content-Type: application/json" \
  -d '{"newValue":"98","reason":"Transcription error in original entry"}'

# 9. Security auditor reviews the (paginated) audit trail (REQ-4.7.4)
curl -H "Authorization: Bearer $AUDITOR_TOKEN" "http://localhost:8082/api/v1/audit?page=0&size=20"

# 10. Analytics dashboard data
curl -H "Authorization: Bearer $VERIFIER_TOKEN" http://localhost:8082/api/v1/analytics/summary

# 11. Access token expired? Refresh it without logging in again
curl -X POST http://localhost:8082/api/v1/auth/refresh \
  -H "Content-Type: application/json" -d "{\"refreshToken\":\"$REFRESH_TOKEN\"}"
```

## Requirement / feature coverage

| Feature | Implemented by |
|---|---|
| 4.1 Test Catalog Management | `TestCatalogService`, `TestCatalogController` |
| 4.2 Order & Specimen Management | `OrderService`, `SpecimenService`, `CustodyEvent` |
| 4.3 Work Queue & Analyzer Integration | `WorkQueueService`, `analyzer.proto`, `AnalyzerGrpcServiceImpl`, `ResultIngestionService` |
| 4.4 Quality Control (+ statistical rule) | `QcService`, `QcRule` |
| 4.5 Result Verification and Release | `VerificationService` |
| 4.6 Result Correction and Versioning | `CorrectionService`, `ResultVersion` |
| 4.7 Audit Logging & Authorization | `AuditService`, `AuditAspect`, `Auditable`, `SecurityConfig` |
| 4.8 Secure REST and GraphQL | all `web/*Controller`, `ResultGraphQLController`, `GraphQlConfig`, `ResultVisibilityPolicy` |
| Workflow state machine (Appendix B) | `WorkflowState`, `WorkflowStateMachine` |
| Distributed tracing | Micrometer/Brave + Zipkin; used explicitly in `AuditAspect`, `ResultIngestionService` |
| JWT auth + rate limiting | `JwtService`, `JwtAuthenticationFilter`, `LoginRateLimiter`, `AuthController` |
| Live updates | `WebSocketConfig`, `StompAuthChannelInterceptor`, `WorkflowEventPublisher` |
| Caching / pagination | `AnalyticsService` (`@Cacheable`), `RedisCacheConfig` (JSON serialization under the `docker` profile), `ResultsController`, `AuditController`, `NotificationController` |
| PDF reports | `PdfReportService`, `ReportController`, `ResultVisibilityPolicy` |
| Analytics dashboard | `AnalyticsService`, `AnalyticsController` |
| SLA monitoring | `SlaMonitorService`, `Notification`, `NotificationController` |
| Digital signatures | `SignatureService`, wired into `VerificationService`/`CorrectionService` |
| FHIR export | `FhirExportService`, `FhirController`, `ResultVisibilityPolicy` |
| Patient portal | `Role.PATIENT`, `LabOrder.patientUsername`, `PatientPortalController`, `ResultVisibilityPolicy` |
| Dashboard / i18n | `static/index.html`, `static/css/app.css`, `static/js/app.js`, `static/js/i18n.js` |
| Containerized deployment | `Dockerfile`, `docker-compose.yml`, `application-docker.yml` |

## What's intentionally simplified (be upfront about this in your report)

A few of the more ambitious ideas were scoped down to something honest and
correct for a course project, rather than faked:

- **FHIR export** (`FhirExportService`) produces one `Observation` resource
  per result. It is **not** a spec-compliant FHIR server - no capability
  statement, no `_search`/paging, no terminology validation, no its own
  `Patient`/`ServiceRequest` resources. A real HIS integration should use a
  proper FHIR library (e.g. HAPI FHIR) instead of hand-built JSON.
- **Statistical QC** uses a z-score against the historical mean/standard
  deviation of released results for the same test - a lightweight,
  dependency-free substitute for a trained ML anomaly model, appropriate
  for course-project scope.
- **Email/SMS notifications** are not implemented - only in-app +
  WebSocket notifications. `NotificationController`/`Notification` are the
  extension point; wiring in a provider (e.g. Twilio, SMTP) is a matter of
  calling out to it wherever `WorkflowEventPublisher.notification(...)` is
  already called.
- **RSA signing keys** are generated in memory at each application
  startup (`SignatureService`), so a signature cannot be re-verified after
  a restart with a different key. A real deployment should load a
  persistent keypair from a secrets manager / HSM.
- **JWTs are stateless** (no server-side session/allow-list), so a
  compromised token cannot be revoked before it naturally expires
  (default 30 min for access tokens).

## Security notes (read before the attack/rework phase)

- **Result visibility is enforced in one place.** `ResultVisibilityPolicy`
  (in `service/`) is the single source of truth for "a pending/QC-failed
  result must never be exposed externally" (REQ-4.8.2). GraphQL, the PDF
  report, the FHIR export, and the patient portal all delegate to it
  instead of each re-implementing the check - so a new export format
  can't silently reintroduce an information-disclosure bug by checking
  state in only one of several places (this is exactly the kind of
  inconsistency an access-control attack test should probe for).
- **The same restriction applies to the live WebSocket topics.**
  `/topic/notifications`, `/topic/results`, and `/topic/work-queue` carry
  the same internal-state metadata (barcodes, workflow stages, QC status)
  as the REST endpoints that restrict it to lab-staff roles
  (`ResultsController`, `NotificationController`) - a broadcast STOMP
  topic would otherwise bypass that restriction entirely, since Spring's
  simple in-memory broker does not filter topic messages by role on its
  own. `StompAuthChannelInterceptor` rejects a SUBSCRIBE to these topics
  from a CLINICIAN/PATIENT session; the dashboard (`app.js`) mirrors this
  by simply not attempting the subscription for those roles.
- **No built-in secrets.** There is no default `JWT_SECRET`, analyzer key or
  demo password in the project. If `JWT_SECRET` is not set, a random signing
  key is generated per run (logins end when the app restarts); set
  `JWT_SECRET` (32+ random characters) to keep sessions. The old public
  placeholder value is refused. Likewise `ANALYZER_API_KEY` (gRPC) and
  `SEED_PASSWORD` (demo accounts) are optional - if empty, random values are
  generated and printed once.
- **Token revocation.** Logout revokes the tokens on the server; refresh
  tokens are single-use and re-using one revokes all of that user's sessions.
- **The gRPC analyzer port requires an API key**, listens on `127.0.0.1` by
  default (`GRPC_BIND_ADDRESS`), validates every field, and caps message size.
- CSRF protection is disabled (justified in `SecurityConfig`'s comments:
  stateless token auth has no session-riding CSRF vector). The H2 console is
  off by default; when enabled it accepts only requests from this machine
  (a dedicated filter chain, `H2ConsoleSecurityConfig`); GraphiQL is off by default
  (it cannot load under the strict CSP + JWT auth; test GraphQL with PowerShell/Postman, see the Dari guide section 7.3).
- Login is rate-limited **in memory only** (`LoginRateLimiter`) - adequate
  for a single-instance demo, not for a multi-instance production
  deployment (move the counters to Redis, which is already provisioned).
- Run `mvn org.owasp:dependency-check-maven:check` for a dependency
  vulnerability scan as part of your attack/rework report.
- The Content-Security-Policy no longer allows `'unsafe-inline'`: the
  dashboard uses external scripts, `addEventListener`, and CSS classes only.
- **Supply chain (OWASP 2025 A03):** the three frontend libraries load from
  a CDN until you run `scripts\vendor-frontend-libs.ps1` (needs internet
  once), which self-hosts them and removes the CDN from the CSP.
- **Full security document and attack test plan:** `docs/SECURITY.md`.
