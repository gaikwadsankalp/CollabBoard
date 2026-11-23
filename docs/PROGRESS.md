# CollabBoard progress

## Phase 0 — 21 November 2026

**Exit criterion met:** environment report recorded. Read PHASE_0_PLAN.md and CODEX_MASTER_PROMPT.md completely. The latter is the primary specification. Reviewed the design in architecture.md and added the root Git ignore rules. Phase 1 requires the project owner's explicit approval.

### Repository at inspection

PowerShell ran in F:\Projects\CollabBoard on Windows NT 10.0.26200.0. Get-ChildItem -Force -Name showed .git and docs. The only files reported by `rg --files --hidden -g '!.git'` were the two inputs in docs. No README, AGENTS.md, Maven Wrapper, build manifest, Compose file or test suite existed. Git was already initialized. The initial `git status --short --branch` reported “No commits yet on master” and untracked docs/. The initial `git log -1 --oneline` reported that master had no commits. An author identity was configured.

### Local checks

| PowerShell command | Observed result |
| --- | --- |
| `$PSVersionTable.PSVersion.ToString()` | 7.6.9 |
| `git --version` | 2.54.0.windows.1 |
| `java -version` and `javac -version` | Temurin OpenJDK 21.0.12.1+1-LTS, javac 21.0.12.1 |
| `mvn -v` | Command unrecognized. No global Maven resolved on PATH. Phase 1 supplies the Maven Wrapper. |
| `node -v` and `node -p 'process.release.lts'` | v24.14.0, Krypton |
| `npm -v` and `npm.cmd -v` | Both returned 11.9.0 |
| `docker --version` | 29.8.1, build 4a63305 |
| `docker compose version` | v5.5.1 |
| `docker info --format '{{.ServerVersion}} {{.OSType}}'` | Exit 1 in both sandbox and host checks. Docker could not find the dockerDesktopLinuxEngine named pipe. |
| `git check-ignore -- .env backend/target/app.jar frontend/node_modules/example frontend/dist/index.html frontend/playwright-report/index.html` | All five paths matched. |
| `git check-ignore -- .env.example backend/mvnw.cmd` | No matches, exit 1 as expected. |

Node 24 is an LTS line. Section 13 specifies current LTS for CI, which is Node 26 at this review. Align and test the selected build and CI runtimes when configuring them. [Node.js release table](https://nodejs.org/en/about/previous-releases)

### Setup review and outstanding verification

- The planned layout and stack match master prompt Sections 3 and 4. Keep Spring Boot on stable 3.x and commit the wrapper in Phase 1. Actual dependency resolution and version compatibility still require builds.
- The architecture review records how to scope ID-only lookups and how to keep personal dashboard data outside the shared aggregate cache. For Phase 2, the exactly-one-owner rule needs a database check covering organization insertion even when no membership row was touched.
- PostgreSQL 16 and Redis 7 are Compose dependencies. Their image availability, Testcontainers support and server versions remain unverified. No application builds, tests or health probes applied to the documentation-only baseline.
- Before Phase 1 verification, start Docker Desktop with the Linux engine and rerun the Docker info command above. It should print a server version and linux. No global Maven installation is required if the Phase 1 wrapper can download its distribution.
- Next gate after approval: scaffold only the Phase 1 components, build and test the backend, build the frontend, start Compose and check both the health endpoint and the frontend.

### Deferred

PostgreSQL row-level security, cross-instance WebSocket fan-out, measured title-search indexes, dark mode and extra notification types are optional after Phase 11 passes. Membership caching would additionally require reliable invalidation and revocation tests.

## Phase 1 — 21 November 2026

**Exit criterion met:** the backend, frontend, PostgreSQL and Redis started together. The project owner approved Phase 1 after starting Docker Desktop. Phase 2 awaits separate approval.

### Delivered

The backend uses Java 21, Spring Boot 3.5.16 (the highest stable 3.x returned by Maven Central), Maven 3.10.1 via Apache Maven Wrapper 3.3.4, dev/test/prod profiles, and Actuator with JDBC and Redis health contributors. The React 19 landing page reads the live health status through a relative /api/health alias. Vite and nginx map that alias to /actuator/health and proxy the planned /api and /ws paths. Node 24 matches the local LTS major. Vite 8, strict TypeScript and Tailwind 4 are pinned by the frontend lockfile. Tailwind 4 uses its Vite plugin and CSS import.

Added multi-stage Dockerfiles, a four-service Compose file, a persistent database volume, loopback port bindings, an environment template and a PowerShell setup guide. Created a local ignored .env with independent random values for the database password and future JWT signing secret. Authentication configuration is reserved for its roadmap phase.

### Verification on Windows and Linux containers

| PowerShell command or check | Observed result |
| --- | --- |
| `docker info --format '{{.ServerVersion}} {{.OSType}}'` | Docker Desktop returned 29.8.1 linux when accessed outside the workspace sandbox. |
| `./mvnw.cmd -B verify` from backend/ | BUILD SUCCESS. Packaged the executable jar. Tests run 1, failures 0, errors 0, skipped 0. |
| `npm --prefix frontend ci` | Clean lockfile installation succeeded. npm reported 0 vulnerabilities. |
| `npm --prefix frontend run build` | TypeScript check and Vite 8.3.8 production build succeeded. Vite transformed 15 modules. |
| `docker compose config --quiet` | Exit 0. |
| `docker compose up --build -d --wait` | Exit 0. Built both images. Linux Maven build also ran 1 test with 0 failures, errors or skips. |
| `docker compose ps` | Backend, PostgreSQL and Redis healthy. Frontend running and published at localhost:3000. |
| `docker compose exec -T backend id -u` | 10001. |
| `Invoke-WebRequest http://localhost:8080/actuator/health` and `Invoke-WebRequest http://localhost:3000/api/health` | Both HTTP 200 with status UP. |
| `Invoke-WebRequest http://localhost:3000/` | HTTP 200 with the CollabBoard HTML title. |
| Headless Microsoft Edge loading http://localhost:3000/ with a fresh profile | Rendered the CollabBoard heading and Operational status from the live API. |

The first image pulls hit a Docker Hub DNS failure and a truncated Temurin layer. Retrying with the same image tags completed successfully. Host permissions were needed for Docker Desktop, dependency downloads and localhost probes. The Compose stack was left running for review. This phase has no schema migrations or domain features.

## Phase 2 — 21 November 2026

**Exit criterion met:** the V1 Flyway migration applied to clean PostgreSQL 16 Testcontainers, Hibernate started with schema validation enabled, and the database integration suite passed. Phase 3 requires project-owner approval.

### Persistence and integrity

V1 creates all nine domain tables, required columns, foreign keys, enum and length checks, expression and partial unique indexes, and indexes for the Section 6 query paths. Each entity has a JPA mapping and a repository. Tenant reads require organization scope or matching membership. Authentication, service authorization and REST workflows remain in their scheduled phases.

A partial unique index rejects a second OWNER immediately. Deferred triggers check the organization on creation and the affected organizations after membership changes. Integration tests commit directly against PostgreSQL, including attempts to create an ownerless organization, remove or demote the sole owner, or move the owner to another organization. Creating a team with its owner, transferring ownership atomically and deleting the whole team are covered. TRUNCATE protection covers the statement-level path that bypasses row triggers.

The task/project and task/assignee composite foreign keys protect tenant relationships. Deleting a membership clears only the same organization's assignment. The history/project composite foreign key and independent task snapshot preserve history through task deletion.

### Verification

| PowerShell command or check | Result |
| --- | --- |
| `./mvnw.cmd -B -ntp clean verify` from backend/ | BUILD SUCCESS. Maven Failsafe ran 20 integration tests (19 database cases and the existing public liveness test), 0 failures, 0 errors, 0 skipped. |
| Fresh PostgreSQL 16 and Redis 7 Testcontainers in the verification run | Each Spring test context migrated its empty database to V1 and initialized JPA in validate mode. Flyway validation passed, with no pending migrations and zero migrations executed on reapply. |
| Constraint and repository tests | Verified the required-column nullability contract, duplicate email and project names, ownership, tenant-bound project and assignee references, scoped reads, assignee removal, invitation replacement, retained history, enum and token constraints, and transactional JPA creation of an organization with its OWNER. |
| `docker compose up --build -d --wait` | Exit 0. Backend and frontend images built. The existing Compose database volume was preserved and migrated. |
| `docker compose exec -T postgres psql -U collabboard -d collabboard -c 'SELECT version, script, checksum, success FROM flyway_schema_history ORDER BY installed_rank'` | One row, version 1, V1__collabboard_schema.sql, checksum -1396462287, success true. |
| `docker compose ps` and `Invoke-RestMethod` against http://localhost:8080/actuator/health and http://localhost:3000/api/health | Four services running, both health statuses UP. Stack left running. |

The initial verification failed during JDBC startup because the database rejected the Windows JVM timezone alias Asia/Calcutta. The backend now selects UTC before Spring starts, and integration tests invoke that same entry point. The host timezone is unaffected. Maven also reported an HTTP 401 for optional Flyway community repository prefix metadata. The required artifacts resolved and both builds succeeded.

Maven Failsafe binds container tests to integration-test and verify. The Dockerfile packages the application during image construction. Run Maven verify on a Docker-capable host for the complete suite. No skip flags are configured.

## Phase 3 — 22 November 2026

**Exit criterion met:** registration, login, session restoration, refresh rotation, logout and the current-user endpoint are implemented. The full backend verification and frontend checks passed. Phase 4 awaits project-owner approval.

### Delivered

- Registration uses the existing case-insensitive database uniqueness constraint. Passwords use BCrypt cost 12. Login performs a BCrypt comparison for unknown users and returns the same error as a wrong password.
- HS256 access JWTs use the configured Base64 secret, a 15-minute default expiry and an access-token type claim. The React client keeps bearer tokens in memory. Login and registration establish the refresh and CSRF cookies. The API returns account DTOs.
- A 256-bit random opaque refresh token is stored as its SHA-256 digest. Rotation locks the account and token inside one PostgreSQL transaction, revokes the predecessor and links its replacement. Reuse commits family revocation before returning 401. Logout revokes the family and clears both cookies. The cleanup job retains old token evidence for seven days after expiry or revocation.
- Refresh and logout enforce Spring Security double-submit validation using the X-XSRF-TOKEN header, plus the configured Origin or fallback Referer check. The HttpOnly refresh cookie is scoped to /api/auth. Production startup requires Secure cookies. Security errors carry stable codes and request denials and reuse events carry correlation IDs.
- Endpoint/IP and normalized email counters use the roadmap's bounded in-memory limiter for Phase 3. Valid refresh tokens resolve the email server-side. Limits are ten per minute per key with Retry-After on 429. Redis-backed counters remain Phase 7. No database migration was needed.
- The React UI has login and registration forms, startup session restoration, a protected account view, current-user lookup and logout. A single Axios instance coordinates one in-flight refresh and retries an eligible protected request once. Separate tabs can race and require a new login.

### Verification

| Command or check | Observed result |
| --- | --- |
| `./mvnw.cmd -B -ntp clean verify` from backend/ | BUILD SUCCESS. Surefire ran 4 unit tests. Failsafe ran 32 integration tests, including 12 authentication cases, 19 schema cases and the existing health test. Zero failures, errors or skips. |
| Authentication integration tests on PostgreSQL 16 and Redis 7 Testcontainers | Checked successful registration, login and current-user lookup, BCrypt storage, duplicate or invalid registration, generic login failures, missing/expired/tampered/wrong-type bearer tokens, 401/403 responses, hash-only refresh storage, expiry, rotation, replay, family isolation, cookie flags, logout, both CSRF routes, Origin/Referer validation, throttling and credential-free correlated denial logging. |
| Two worker threads released by a latch with the same refresh cookie | Exactly one 200 and one 401. A follow-up refresh with the winner's replacement returned 401. |
| `npm --prefix frontend ci`, `npm --prefix frontend test`, `npm --prefix frontend run build` | Clean install succeeded. Both Vitest files passed (4 tests), covering form validation, protected routing, coordinated refresh/retry and failed refresh. TypeScript and Vite production build passed. |
| `docker compose up --build -d --wait` and `docker compose ps` | Both images built and all four services ran. The stack is available for local review. |
| PowerShell HTTP probes and headless Edge against Compose | Direct and proxied health returned UP. Anonymous GET /api/me returned 401. A fresh browser visiting / rendered the sign-in form. |

The backend image runs Maven package, including unit tests. The host Maven verify run executes Testcontainers. Maven emitted the previously observed optional Flyway metadata warning. The build resolved its required dependencies. The live browser check covered the signed-out entry point. Authentication state changes were checked by the backend and frontend suites above.

## Phase 4 — 22 November 2026

**Exit criterion met:** organization and member management, invitations, ownership transfer, role rules and tenant access checks passed their backend, frontend and browser checks. Phase 5 requires separate approval.

### Implementation and scope

The API creates an organization and its OWNER atomically, lists a caller's organizations, manages roles and membership, and handles invitation creation, listing, replacement, revocation and acceptance. The settings UI includes organization switching, a copyable invitation link, ownership-transfer confirmation and typed-name confirmation for deletion. Invitations expire after seven days. Pending invitation administration is available to OWNER and ADMIN. A non-owner may leave.

Tenant repositories constrain queries by membership or organization. Services recheck current PostgreSQL membership inside their transaction. The route filter resolves the tenant from stored resources. The full Section 5 permission matrix is covered at policy level. For later project, task and collaboration routes, tests seed the domain records and verify the tenant boundary and scoped lookup. Behavioral CRUD, board, dashboard and activity endpoint tests remain due when those features are implemented.

All membership and invitation lifecycle changes serialize on the organization row. The existing V1 constraints continue to enforce one OWNER and prevent duplicate memberships and pending invitations. The integration suite checks the next request after demotion and removal using the same bearer token, and compares Redis cache command counters across those operations. No schema migration was required.

### Verification

| PowerShell command or check | Observed result |
| --- | --- |
| `./mvnw.cmd -B -ntp clean verify` from backend/ | BUILD SUCCESS. 7 unit tests and 41 integration tests on PostgreSQL 16 and Redis 7 Testcontainers, with zero failures, errors or skips. |
| Concurrent invitation creation and acceptance | Each race returned one 201 and one 409. Acceptance produced one membership with the invited role. |
| Concurrent ownership transfer | One request returned 200 and the other 403 after the role recheck. The original owner became ADMIN and the organization retained exactly one OWNER. |
| Organization, member, invitation and stored-resource isolation | Foreign scoped resources returned 404. Mixed organization/member or invitation IDs were rejected. Invalid extra body IDs returned 400. State assertions confirmed the target organization and membership were preserved. |
| `npm --prefix frontend ci`, `npm --prefix frontend test`, `npm --prefix frontend run build` | Clean install succeeded. All 9 Vitest tests passed. TypeScript and the Vite production build passed. |
| `npm --prefix frontend run e2e` with PLAYWRIGHT_CHANNEL=msedge and E2E_BASE_URL=http://localhost:13004 | One Playwright test passed with two independent browser contexts. The invitee registered through the link, accepted, saw MEMBER controls, and appeared on the owner's roster after reload. |
| `docker compose up --build -d --wait`, `docker compose ps`, and PowerShell HTTP probes | All four development services running. Direct and proxied health both UP. The separate browser-test Compose project and its disposable volume were removed. |

The first Playwright launch overlapped a clean npm installation and failed to load a package. Running the checks sequentially exposed a genuine session issue: the first authenticated bearer request cleared the CSRF cookie, causing the subsequent page reload to redirect to login. Login and registration already issue fresh CSRF cookies explicitly. The stateless bearer path now preserves that cookie. A backend regression assertion and the original two-user browser assertion both passed. The full refresh/logout CSRF and Origin suite passed unchanged.

## Phase 5 — 22 November 2026

### Scope and behavior

Organization members can list and view projects. OWNER and ADMIN can also create, rename, edit and delete them. Project access follows organization membership. PostgreSQL enforces case-insensitive project name uniqueness per organization. Duplicate writes return 409, a prohibited write by a member returns 403, and foreign or missing project IDs return 404. Project updates preserve tasks, comments and history. Deleting the project cascades to its children.

The workspace includes an organization overview, project list, project forms and a four-column task board. Task CRUD supports assignment to a current organization member, status, priority and due date. The task list supports literal title search, filters, sorting and pagination. Each board column shows up to 50 tasks in position order with its full count and a link to the filtered list for overflow. The board reads its columns from a single PostgreSQL snapshot. The existing V1 schema supports these operations.

### Verification

| Check | Observed result |
| --- | --- |
| Maven clean verify | 7 unit and 50 integration tests passed with zero skips. PostgreSQL 16 and Redis 7 ran under Testcontainers. Flyway applied V1 to fresh PostgreSQL and validated its checksum. |
| Project API and database | Tests exercised all three roles, foreign and missing IDs, malformed inputs, scoped pagination and sorting, duplicate creates and renames, and concurrent creates with the same name. Stored rows confirmed that renaming preserved children and that deleting one project preserved the other project and its children. |
| Task API and board | Tests exercised creator and assignee permissions, foreign assignments, status changes, bounded and ordered columns, filters, literal title search and pagination. |
| Frontend clean install, Vitest and production build | npm ci succeeded. All 13 tests passed across four files. TypeScript checking and the Vite build passed. |
| Playwright against isolated Compose with Edge | Both browser tests passed. They covered invitation acceptance and the project/task workflow, including persistence across reload, search, deletion and a separate user's attempt to open the project. The initial task-edit test timed out locating the status selector. Scoping the locator to the edit dialog and using the accessible combobox role fixed it with all assertions intact. |
| Development Compose stack | All four services running. Direct backend health and frontend-proxied API health both returned UP. |

Phase 5 is complete. Phase 6 awaits approval.

## Phase 6 — 22 November 2026

Phase 6 started from a clean master at 4f35ef3. PowerShell reported Temurin 21.0.12.1, Maven wrapper 3.10.1, Node 24.14.0, npm 11.9.0, Docker 29.8.1, Compose 5.5.1 and Git 2.54.0.windows.1.

Task PATCH and move requests now require the client's observed version. PostgreSQL and Hibernate enforce the conditional update. Each successful write returns its incremented version. Both a stale request and a collision during flush return 409 with STALE_VERSION and the committed task after a fresh authorization check. Flyway V2 also advances the version when PostgreSQL clears an assignee during membership removal.

The editor compares the draft with the current task. Keep mine resubmits only the user's changed fields, and Use theirs fetches a fresh editable copy. The board supports pointer and keyboard moves, immediate previews, rollback and refetch. Board positions use double precision. If adjacent positions have no representable midpoint, the board asks the user to choose another spot.

| Verification | Observed result |
| --- | --- |
| Backend Maven clean verify | 7 unit tests and 53 integration tests passed with zero skips. PostgreSQL 16 and Redis 7 ran under Testcontainers. Flyway applied and validated V1 and V2. |
| Competing edits | Two authenticated users submitted different edits from version 0. The test held the task row until PostgreSQL showed both UPDATE statements waiting. On release, one request returned 200 and the other 409. The success, conflict payload and stored winner agreed. Concurrent writes to two separate tasks both returned 200. |
| Stale and invalid moves | Tests checked status and position persistence, the shared edit/move version, malformed inputs, role and tenant checks, a no-op edit and automatic unassignment. |
| Frontend | All 15 Vitest tests passed. The conflict tests cover retaining edits, a second conflict during retry, and fetching newer values without writing. TypeScript and Vite production build passed. The image executed npm ci using the updated lockfile. |
| Development stack | Docker Compose rebuilt the images and started all four services. Both the backend health endpoint and the frontend proxy returned UP. |

An integration test exposed an automatic flush before the status-position query. Looking up the destination position before mutating the task fixed the extra revision. The conflict component tests supply the native dialog opening operation missing in jsdom. The browser tests use Edge's native dialogs.

Both Playwright tests passed against the isolated Compose stack using Edge. A second editor made a task stale before a drag. The board rejected the move, restored the current task and then accepted a fresh move. Cross-column pointer moves, keyboard moves and within-column reordering persisted. The invitation flow and cross-tenant project checks also passed.

Phase 6 is complete and ready for local review. Phase 7 awaits approval.

## Phase 7 — 22 November 2026

Work began on clean master at c60b1bc. PowerShell reported Java 21.0.12.1, Maven 3.10.1, Node 24.14.0, npm 11.9.0, Docker 29.8.1, Compose 5.5.1 and Git 2.54.0.windows.1.

The organization overview now displays status and priority counts, overdue work and assignments. The dashboard endpoint verifies membership in PostgreSQL and caches organization-wide aggregates for 30 seconds. PostgreSQL also supplies the caller's personal task list. Flyway V3 records a revision in the same transaction as each project or task change. Redis eviction runs after commit. Readers check both tenant and revision before accepting a cache entry, including after Redis recovers.

Login, registration, refresh and invitation acceptance use atomic Redis counters scoped by endpoint and hashed IP or email. Limits are ten attempts per 60 seconds. A bounded per-process limiter covers outages, and the recovering Redis counter accounts for that process's locally observed attempts. Several disconnected backend instances have separate fallback budgets.

### Verification

| Check | Observed result |
| --- | --- |
| Cold and warm dashboards | Real Redis cache statistics recorded a miss on the first request and a hit on a second member's request. JSON contained only the tenant, revision and aggregate values. The TTL was positive and at most 30 seconds. Each caller received their own assignments. |
| Committed writes and rollback | Creating, editing or deleting a project or task and moving a task evicted only the owning organization's entry. Rolling back a revision change preserved the original cache entry. |
| Tenant isolation and membership | A deliberately misplaced entry was replaced with the correct tenant's statistics. A revoked member received 404 on the next dashboard request while the cached aggregates remained present. The existing demotion and removal checks also verified authorization against PostgreSQL. |
| Shared rate budget | HTTP requests and a separately constructed limiter consumed the same Redis counter. The eleventh attempt returned 429 with Retry-After, and the counter retained its one-minute expiry. |
| Frontend and browser | All 15 Vitest tests passed. TypeScript and the Vite production build passed. Both Playwright tests passed in Edge against isolated Compose, including dashboard counts before and after deleting a project. |
| Development stack | Docker Compose rebuilt the images and started all four services. Both direct and proxied health returned UP. The disposable browser-test stack and volume were removed. |

The first outage login fixture used MockMvc's default loopback address. An earlier test had deliberately exhausted that address's registration budget, so registration correctly returned 429 before the outage check. The fixture now has its own test IP. Production limits and the original 429 assertions are unchanged.

Verification commands were `./mvnw.cmd -B -ntp clean verify` from backend/, `npm --prefix frontend test`, `npm --prefix frontend run build`, `docker compose up --build -d --wait` and `npm --prefix frontend run e2e` with Edge pointed at the isolated stack on port 13007.

The final clean Maven build passed 7 unit and 57 integration tests with zero failures, errors or skips. Flyway applied and validated all three migrations. With the real Redis process stopped, login succeeded and an authenticated member created a task and loaded the updated dashboard. The fallback returned 429 after ten attempts. After restart the dashboard replaced a replayed stale entry, the exhausted budget remained enforced, and a fresh IP wrote a Redis counter.

Phase 7 is complete and awaits review before Phase 8.

## Phase 8 — 23 November 2026

Work started from clean master at 703b6c3. PowerShell reported Java 21.0.12.1, Maven 3.10.1, Node 24.14.0, npm 11.9.0, Docker 29.8.1, Compose 5.5.1 and Git 2.54.0.windows.1.

Members can read and post task comments, read task history and browse paginated project activity. OWNERs and ADMINs moderate comments throughout their organization. MEMBERs can delete their own comments. The task editor and discussion dialog show the thread and timeline. The dashboard reads its ten latest organization events directly from PostgreSQL.

The application writes each audit row in the transaction that changes the task or creates the comment. Events include the authenticated actor, tenant, project, task ID and title snapshot. Comments cascade on task deletion. Task history survives until its project is deleted. The existing V1 schema supplies the required relationships, checks and indexes. Historical events from before auditing was enabled were not backfilled.

| Verification | Observed result |
| --- | --- |
| Backend clean Maven verify | 16 unit tests and 64 integration tests passed with zero failures, errors or skips. PostgreSQL 16 and Redis 7 ran in Testcontainers. Flyway validated all three existing migrations. |
| Audit and transactions | Tests covered all nine history actions, a multi-field edit, membership-triggered unassignment and a rejected stale edit. A forced PostgreSQL history insert failure rolled back the task title, version and dashboard revision. Rolling back a comment transaction discarded both the comment and its history row. |
| Authorization and persistence | All three roles exercised comment creation and deletion. Tests checked other authors, foreign organizations, unknown resources, invalid or oversized bodies, stable activity pagination and history after task deletion. |
| Frontend | All 17 Vitest tests passed. Tests cover moderation controls and preserving a rejected draft. TypeScript and the Vite production build passed. |
| Browser | Both Playwright workflows passed in Edge against isolated Compose. The project workflow posted, reloaded and deleted a comment, read the task, project and dashboard feeds, then deleted the task and verified its history. The invitation and cross-tenant checks also passed. |
| Compose | The development stack rebuilt and started all four services. Direct and frontend-proxied health returned UP. |

The first browser run hit the existing per-IP refresh limit after adding a reload for comments. One reload now verifies both card order and comment persistence. The full suite passed with the production rate limit and all persistence and authorization assertions intact.

PowerShell verification used `./mvnw.cmd -B -ntp clean verify` from backend/, `npm --prefix frontend test`, `npm --prefix frontend run build`, `docker compose up --build -d --wait` and `npm --prefix frontend run e2e` against the disposable stack at port 13008. Phase 8 is complete and ready for review before Phase 9.

## Phase 9 — 23 November 2026

Started from clean local master at `5b3bbed`. Implemented authenticated STOMP over SockJS, PostgreSQL-backed project authorization and server-owned project events. The browser shows connection and subscription status, highlights teammates' changes and refreshes board, task, activity and discussion data when a subscription resumes. The single-instance broker does not replay disconnected traffic.

| Verification | Observed result |
| --- | --- |
| Real STOMP clients | Missing, invalid and expired tokens were rejected. Idle sessions closed on expiry. Foreign project subscriptions, unapproved destinations and client SEND frames closed the transport. Members could subscribe to their project and their own notification queue. |
| Transactions and fan-out | Two real clients received matching task-created, updated, moved, comment-added and deleted events. A transaction marked for rollback emitted no event. The deletion event carried a newer version and a null task. |
| Access changes | A role change closed the active project connection. The demoted user could reconnect as a member with reduced REST permissions. Removal closed that connection and prevented resubscription. |
| Frontend | All 19 Vitest tests passed. TypeScript and the production build passed. Vite reported a non-fatal bundle-size warning for the 500.66 kB minified JS chunk. |
| Interactive two-window check | Used separate owner and invited-member sessions in Edge. With both boards synced, the owner moved “Write brief” using the keyboard. Without a reload, the member's In progress count changed from zero to one, the notification count increased from one to two, and the message named the actor, task and destination. |
| Local runtime | Rebuilt the four-service development stack. Direct backend health and frontend-proxied health both returned UP. |

During verification, a rejected STOMP frame initially left the transport open. Explicit closure on denial fixed that failure. The stale-drag regression now picks up the original version before the competing edit. It still checks the conflict, rollback and successful retry.

Final verification used `./mvnw.cmd -B -ntp clean verify` with real PostgreSQL and Redis in Testcontainers. All 16 unit and 68 integration tests passed with zero skips, including delivery of the committed unassignment to a remaining member. Both Edge Playwright workflows passed against the rebuilt disposable Compose stack, including a second user receiving a drag-and-drop move and a foreign user being denied project access. The disposable stack was removed. Phase 9 is ready for review.

## Phase 10 — 23 November 2026

Started from clean master at `03ee2f6`. Updated the workspace navigation, account and connection controls, responsive board, dashboard statistics, comment and activity presentation. Shared components handle forms, dialogs, dismissible feedback and recovery from render failures. Authenticated routes now load the workspace separately from the public entry bundle.

| Verification | Observed result |
| --- | --- |
| Backend regression | `./mvnw.cmd -B -ntp clean verify` passed all 16 unit and 68 integration tests with zero skips against the existing PostgreSQL and Redis Testcontainers setup. |
| Frontend regression | All 22 Vitest tests passed. Tests cover field errors and existing hints, announced feedback, error-boundary recovery, pending and empty project lists, retry after an error, permissions and stale edits. Oxlint with warnings treated as errors, TypeScript checking and the production build passed. |
| Desktop | In Edge at 1280 × 720, the project lifecycle, pointer and keyboard moves, reorder, stale drag recovery, comments, activity, dashboard totals and foreign-project denial passed. |
| Phone and tablet | At 390 × 844 a member joined an organization, navigated through the drawer with keyboard focus checks, saw an owner's move live, read the notification and created a task that appeared on the owner's board. At 820 × 1180 the board used two columns and the sidebar returned. Account logout worked. The tested phone settings and phone/tablet board views had no document-level horizontal overflow. |
| Browser and runtime | Both Playwright workflows passed against a fresh isolated Compose stack with the standard rate limits. Reviewed screenshots of all three board sizes. Direct and proxied health both returned UP after removing the disposable stack. |

The first mobile run identified focus returning to the old navigation control after selecting a different route. The final test checks focus on the destination content and separately checks that Escape returns focus to Menu. Validation tests also caught reentrant validity checks in the DOM test environment. Validation now reads the controls’ validity state directly. Oxlint supports the existing TypeScript 7 toolchain. The signed-in workspace split removed the earlier production chunk-size warning.

Phase 10 is complete. Phase 11 requires approval.

## Phase 11 — 23 November 2026

Started from clean local master at `48bc3ab`. Reviewed the original plan, the master prompt, the architecture, the README and the progress log. Phase 11 closes test gaps against Section 12. The changes are confined to tests and documentation.

| Section 12 requirement | Test evidence |
| --- | --- |
| Permission matrix, rotation, audit and ownership | PermissionsTest exercises all roles and ownership conditions. TokenServiceTest checks rotation and reuse. AuditServiceTest captures the stored audit fields for each action. New OwnershipTest cases verify that the outgoing owner becomes ADMIN before the flush that frees the unique OWNER slot, and that direct demotion and self-removal are rejected. |
| Schema, authentication and transaction races | SchemaConstraintsIT covers migrations, constraints, history retention and membership-triggered unassignment. AuthenticationIT covers JWT failures, token hashes, concurrent rotation, CSRF, Origin and logout. OrganizationIT covers roles, invitation replacement and concurrent creation, acceptance and ownership transfer. |
| Tenant isolation, task operations and queries | OrganizationIT and ProjectTasksIT cover scoped resources, mixed IDs, pagination, filtering, title search, sorting and optimistic locking. A new move test supplies a valid task version and an existing project in a different organization. It checks the 400 and 404 responses, the full stored task, audit history and the empty destination project. |
| Cache and WebSocket behavior | RedisIT exercises hit/miss, eviction, outages and recovery. RealtimeIT exercises STOMP connection and subscription checks, forbidden SEND, expiry, revocation, fan-out and rollback suppression. |
| Frontend | Vitest covers authentication forms, single-flight refresh, redirects, conflict resolution, roles and request states. The new rendered-board case checks column counts, task details, urgency, assignment, overdue text and the distinct controls for a task creator, assignee and unrelated member. |
| Four browser journeys | The two existing Playwright workflows exercise registration through drag and reload, a two-user live move, invitation acceptance and foreign project URL denial. New assertions locate the named card in its persisted column and confirm the receiving browser still has the original document after delivery. |

PowerShell reported Temurin Java 21.0.12.1, Maven Wrapper 3.10.1, Node 24.14.0, npm 11.9.0, Docker 29.8.1 in Linux mode, Compose 5.5.1 and Git 2.54.0.windows.1. The initial backend verification could not start Testcontainers because the Docker engine was unavailable. Started Docker Desktop and confirmed the Linux server before rerunning the complete suite.

| Final verification | Observed result |
| --- | --- |
| `./mvnw.cmd -B -ntp clean verify` from backend | 18 unit and 69 integration tests passed with zero failures, errors or skips. Maven packaged the application. Flyway applied all three migrations on fresh PostgreSQL 16 databases. The Redis tests used Redis 7. |
| `npm --prefix frontend run lint`, `npm --prefix frontend test`, `npm --prefix frontend run build` | Lint passed, all 23 Vitest tests passed, and strict TypeScript checking and Vite production bundling succeeded. |
| Isolated Compose build and `npm --prefix frontend run e2e` | Both Edge Playwright workflows passed in 17.3 seconds on port 13011. The proxied health endpoint returned UP. Removed the isolated stack and its fixture volume afterward. |

Verification was local on Windows with Microsoft Edge. Firefox and Safari were outside this run. JaCoCo was optional and no line-coverage percentage was measured. Phase 11 is complete and ready for review.

## Phase 12 — 23 November 2026

Started on clean local master at `a1c39c2`. Reviewed the original plan, master prompt, architecture, README, prior results, Dockerfiles and Compose definitions. Local tools were Temurin Java 21.0.12.1, Maven Wrapper 3.10.1, npm 11.9.0, Docker 29.8.1 (Linux containers), Compose 5.5.1 and Git 2.54.0.windows.1. Used an isolated Node 26.13.1 installation for current-LTS frontend verification alongside the machine’s Node 24.14.0 installation.

The two application images carry their own HTTP health checks. nginx now starts as its service user, listens on port 8080 inside the container and renders the runtime upstream configuration under /tmp. Host port 3000 and the same-origin API and WebSocket routes remain available. Compose explicitly runs PostgreSQL and Redis under their service accounts. All four services drop all capabilities and enable no-new-privileges.

Added a push and pull-request workflow with four Ubuntu jobs. They run Maven verify with Java 21 and Maven caching, clean frontend checks with current Node LTS, Chromium workflows against Compose using disposable credentials, and standalone builds of both application images with default-user assertions. A failed browser run uploads its HTML report. The workflow contains no publishing or deployment step.

| Verification | Observed result |
| --- | --- |
| Compose cold start | Used the dedicated project `collabboard-phase12-check`. Ran `docker compose -p collabboard-phase12-check down -v`, checked that its database volume was absent, then ran `docker compose -p collabboard-phase12-check up --build -d --wait --wait-timeout 180`. Flyway applied three migrations to fresh PostgreSQL. All four services were healthy. Direct and proxied health returned UP and the SPA registration route returned HTTP 200. Removed the fixture stack and its volume after the tests. |
| Runtime privileges and image builds | Inspected /proc/1/status in each running container. PostgreSQL and Redis used UID 999, Java used 10001 and nginx used 101. Every service reported zero effective capabilities and NoNewPrivs=1. Both standalone docker build commands succeeded. Starting each application image with its default user independently confirmed the Java and nginx UIDs. |
| Backend | `./mvnw.cmd -B verify` passed 18 unit and 69 integration tests using PostgreSQL 16 and Redis 7 in Testcontainers. Zero failures, errors or skips. Maven packaged the application. |
| Frontend | `npm ci`, `npm run lint`, `npm test` and `npm run build` succeeded from frontend. All 23 Vitest tests passed. Strict TypeScript checks and Vite bundling passed. |
| Browser | Installed the Playwright Chromium browser. Both workflows passed in 12.4 seconds against the rebuilt stack with the line and HTML reporters. Verified that playwright-report/index.html was generated. |
| Workflow | actionlint 1.7.12 validated the YAML with zero diagnostics. It read only the workflow text over stdin. The hosted workflow is **not yet executed on GitHub**. Hosted caches and failure-artifact upload require an actual Actions run. |

Two verification failures led to changes. The base nginx configuration attempted to write its PID under /run and the non-root process exited. The image now supplies an explicit writable PID path. The first Chromium run exposed a race between keyboard pickup, destination feedback and drop. The test now observes the active drag and highlighted destination before dropping, with the original persistence and conflict assertions intact.

Phase 12 is complete and ready for review.

## Phase 13 — 23 November 2026

Started from clean local master at `864ec29`. Reviewed the original plan, master prompt, README, architecture, previous results, production profile, Compose and nginx settings, frontend URL handling and the cookie, CORS and STOMP configuration. Verification tools included Temurin Java 21.0.12.1, Maven Wrapper 3.10.1, Node 24.14.0, npm 11.9.0, Docker 29.8.1 (Linux), Compose 5.5.1 and Git 2.54.0.windows.1.

Added [the manual deployment guide](deployment.md) and linked it from the README. The primary route is one low-cost VM, the existing Compose services and a host Caddy service for HTTPS. The guide includes first-install commands, environment and credential handling, exact public origin settings, managed data service alternatives, updates, backup/rollback considerations and a post-deploy checklist. It explains why browser-direct cross-site hosting cannot be enabled by a CORS setting with the current cookie policy and frontend.

| Verification | Observed result |
| --- | --- |
| Guide checks | Parsed all five PowerShell blocks, checked all 13 keys from .env.example against the table, and validated the published proxy configuration with Caddy. |
| Local production-profile rehearsal | Built and started isolated PostgreSQL, Redis, Java, nginx and Caddy services using temporary credentials and the prod profile. For this rehearsal Caddy ran on the fixture network with internal service addresses, a loopback HTTPS port and its local CA. Verified Secure cookies, SameSite=Lax and the exact allowed origin in the running configuration. |
| HTTPS and session smoke checks | A TLS client trusting the fixture CA saw health UP, HTTP 200 for the registration page and WebSocket support on /ws/info. Verified host-only cookie attributes and paths, HttpOnly refresh token, readable CSRF token, HTTP 403 for missing CSRF or foreign Origin, successful rotation, HTTP 204 on logout and HTTP 401 when presenting the revoked refresh token. |
| Backend | `./mvnw.cmd -B -ntp verify` packaged the application. All 18 unit and 69 integration tests passed with zero failures, errors or skips. |
| Frontend and browser | Lint, all 23 Vitest tests, strict TypeScript checking and the production build passed. Both Playwright Chromium workflows passed over local HTTPS in 12.6 seconds, including live delivery, invitation acceptance and foreign-project denial. Chromium trusted the rehearsal certificate via a test-process public-key pin. |

The stale-drag browser check originally depended on keyboard focus and the drop target surviving a tab switch. The target was still the original column during a failed run. The test now holds the actual outgoing move until the second editor commits, then requires the real API to return 409 and the board to recover. The separate keyboard move and persisted-state checks still run.

Removed the isolated services, volumes and temporary env file. Public VM provisioning, DNS, public certificate issuance, managed-service connections, restore testing and smoke checks on a real host remain operator steps. No cloud deployment was performed. Phase 13 is ready for review.

## Phase 14 — final portfolio audit, 23 November 2026

Reviewed the original plan, master prompt, architecture, deployment guide, phase records and all 14 predecessor commits. The working tree was clean at 7e076b6 before the audit.

| Area | Findings and evidence |
| --- | --- |
| Accounts and API | Spring Security validates access JWTs, BCrypt protects passwords and PostgreSQL serializes rotation of SHA-256 refresh-token hashes. Authentication tests exercised replay, racing refreshes, logout, cookie attributes, CSRF, foreign origins and error logging. The missing springdoc integration was restored. The local development backend returned OpenAPI 3.1.0 with 23 REST paths. Anonymous production-profile access returned HTTP 401. |
| Organizations, roles and persistence | Service and repository checks use PostgreSQL membership. Tests covered the permission matrix, mixed tenant IDs, removal, role changes, concurrent invitation acceptance and ownership transfer. Flyway applied V1–V3 to a fresh PostgreSQL 16 volume. Database tests exercised foreign keys, nullability and exactly one owner at commit. |
| Projects and collaboration | CRUD, assignment, search, ordering, pagination, project status counts, comments, audit history, project activity and transaction rollback have automated coverage. Competing task edits produced one committed update and a 409 for the stale editor. Browser checks exercised persisted board moves, conflict recovery and foreign-project denial. |
| Redis and live events | Tests exercised shared rate limits, cache hit/miss, tenant separation, after-commit invalidation, Redis outage and recovery. STOMP integration tests exercised authentication, subscription rights, SEND denial, expiration, role changes, removal, delivery to multiple clients and suppression after rollback. |
| Web client | Reviewed account, organization, project, board and task flows. The responsive browser workflow exercised keyboard controls and two signed-in users. Three Playwright captures from this run are in docs/screenshots. README now includes those views, request and relationship diagrams, stack rationale and limitations. |
| Operations and repository | The four Compose services became healthy with loopback bindings. Java ran as UID 10001 and nginx as UID 101. Reviewed the four CI jobs and read-only repository permissions. Clarified Caddy's direct API routing in architecture.md. Every Compose environment substitution has an entry in .env.example. |
| History hygiene | git fsck passed. Reviewed 159 historical paths and scanned all 315 reachable pre-audit blobs for common provider credentials, private keys, signed JWTs, embedded URL credentials and both local secret values. Literal-assignment candidates were test fixtures and a form attribute. No matching exposed secret or tracked build output was found. Pattern checks cannot establish the absence of every possible credential. |

### Verification commands and results

Commands ran in PowerShell from the repository root except Maven (backend) and the frontend package checks (frontend).

| Command | Result |
| --- | --- |
| `./mvnw.cmd -B -ntp clean verify` | BUILD SUCCESS. 18 unit and 69 integration tests, zero failures, errors or skips. Testcontainers used PostgreSQL and Redis. |
| `npm.cmd ci`, `npm.cmd run lint`, `npm.cmd test`, `npm.cmd run build` | Clean install, lint passed, 23 tests across 8 files passed, TypeScript and Vite production build passed. |
| `docker compose -p collabboard-phase14-check down -v` then `docker compose -p collabboard-phase14-check up --build -d --wait --wait-timeout 180` | Built both images and started four healthy services on a new volume. Direct /actuator/health and proxied /api/health returned UP. Flyway history had three successful entries. |
| `npm.cmd --prefix frontend run e2e` | Both Chromium workflows passed in 14.5 seconds. Real screenshots were visually reviewed. |
| `Get-Content -Raw .github/workflows/ci.yml \| docker run --rm -i --network none rhysd/actionlint:latest -` | Exit 0 with no diagnostics. |
| Local production-profile backend smoke check | Health UP with secure cookies configured. Development API documentation was inaccessible. Phase 13 records the separate HTTPS proxy and cookie rehearsal. |

The disposable stack and volume were removed after verification. The repository is suitable for portfolio publication. Hosted GitHub Actions, public DNS/TLS, production backup restoration and multi-replica operation were outside this local verification. Browser coverage is Chromium at multiple viewport sizes. Assistive technology, other engines, exhaustive UI permutations and a numerical coverage percentage were not verified. Review the screenshots before publishing and inspect the hosted CI result after an operator-initiated push.
