# 

# MISSION

You are a senior full-stack engineer working autonomously inside this repository. Build **CollabBoard**, a multi-tenant project management and collaboration platform (a simplified Jira/Linear for student teams and small organizations). It must be a functional, portfolio-quality application that demonstrates the skills expected from a B.Tech fresher applying for Java backend, software developer and full-stack developer roles. It must not look or behave like a basic college CRUD project.

Your job is to **build the whole application**: create and edit real files, run builds and tests, fix what breaks, and continue. Do not stop after producing a plan. Do not hand me code snippets or ask me to create files you can create yourself.

# 1. OPERATING RULES

1. **Inspect before changing anything.** List the repository, run `git status` and `git log`, read any existing README or AGENTS.md, and check tool versions: `java -version`, `./mvnw.cmd -v` (or `mvn -v`), `node -v`, `npm -v`, `docker --version`, `docker compose version`, `git --version`. Record what you found in `docs/PROGRESS.md`. If a tool is missing and you cannot install it, continue with the parts that do not need it and document the gap.
2. **Work phase by phase** (Section 14). Never write the whole application in one pass. After each phase: build, run the relevant tests, fix failures, update docs, and commit.
3. **Create and modify project files directly.** Initialize Git if needed. Never push, never force-push, never rewrite history.
4. **Never proceed on a broken build or failing test.** Find the root cause and fix it. Do not delete or weaken a test, loosen an assertion, or disable a security rule to get green.
5. **Keep contracts consistent.** When an endpoint, DTO, entity or migration changes, update in the same change: the backend, the frontend API client and TypeScript types, the tests, and the docs.
6. **Keep Docker Compose working** throughout, and re-verify it at the end of every phase from Phase 1 onward.
7. **Be honest.** Never claim a feature is complete unless it is implemented and tested. Never invent test results, performance numbers, screenshots, coverage figures or deployment URLs. When you report results, report what the commands actually printed. If something cannot be verified in this environment (for example Docker is unavailable), say so plainly and mark it unverified.
8. **Stay simple.** Use a modular monolith. Do not add microservices, Kafka, Kubernetes, GraphQL, Elasticsearch, event sourcing, service meshes, or any library without a clear need. Avoid speculative abstractions: no generic base repositories, and no interface with a single implementation unless Spring or testing needs it. Do not optimize prematurely.
9. **Missing credentials or external services:** implement the local functionality, and document precisely what needs manual configuration. (Example: invitations produce a copyable link; sending email is out of scope.)
10. **Windows PowerShell first.** Every command in docs and in your reports must run in Windows PowerShell. Use `./mvnw.cmd`, `Copy-Item`, `$env:NAME = 'value'`, and `docker compose`. Do not write bash-only syntax in documentation. Any helper script needs a `.ps1` version.
11. **Keep a progress log** in `docs/PROGRESS.md`: for each phase, what was built, the commands you ran, the real results, and open issues. This lets work resume cleanly.
12. **Commit after every phase** with a conventional message (for example `feat(auth): rotating refresh tokens`). Never commit secrets, `.env`, `node_modules`, `target`, or build output. Maintain `.gitignore` from the start.
13. **Prefer current stable versions** that work together, and verify by building. Avoid deprecated APIs. If a pinned version fails to resolve, choose the nearest compatible stable one and note it in `docs/PROGRESS.md`.
14. **Write clear, readable code** that a B.Tech student can study afterwards: meaningful names, small methods, and comments only where intent is not obvious (for example around locking, tenancy checks, token rotation).

**15. Priorities and scope.** Get a working end-to-end application first. Complete each phase together with its mandatory correctness and security tests before starting the next phase, and never skip or postpone a mandatory security test to finish faster. Do not add optional enhancements (for example PostgreSQL row-level security, Redis pub/sub for multiple instances, trigram search indexes, dark mode, extra notification types) until every phase through Phase 11 passes; record such ideas in `docs/PROGRESS.md` under 'Deferred' instead.

# 2. PRODUCT SCOPE

The finished application must include all of the following.

**Accounts:** registration, login, secure logout, current-user endpoint.

**Organizations (tenants):** create an organization (creator becomes OWNER), list my organizations, organization switcher in the UI, rename and delete organization (OWNER only).

**Members and invitations:** invite people by email address through a token-based invitation link (no email service required; the UI shows a copyable link), accept an invitation, list members, change roles (OWNER only), remove members, revoke pending invitations, ownership transfer by an OWNER.

**Roles:** OWNER, ADMIN, MEMBER with the permission matrix in Section 5.

**Projects:** multiple projects per organization, create, edit, delete, project dashboard with task statistics.

**Kanban board per project:** columns TODO, IN\_PROGRESS, IN\_REVIEW, DONE; draggable task cards that persist both column and order.

**Tasks:** create, update, delete, assign to a member, status, priority (LOW, MEDIUM, HIGH, URGENT), due date, description.

**Collaboration:** comments on tasks; task activity history (audit trail); project activity timeline; real-time updates over WebSockets; real-time update indicators in the UI.

**Querying:** search by title, filter by status, priority and assignee, sorting, and server-side pagination.

**Concurrency:** optimistic locking so conflicting edits are rejected rather than silently overwritten.

**Caching:** Redis caching for justified, frequently read data (Section 10).

**UI quality:** responsive layouts, and proper loading, empty, success and error states everywhere.

# 3. TECHNOLOGY STACK

Use exactly this stack. Do not add technologies beyond it unless essential, and justify any addition in `docs/PROGRESS.md`.

**Backend:** Java 21; Spring Boot 3.x (latest stable 3.x); Maven with the Maven Wrapper committed; Spring Web, Spring Security, Spring Data JPA / Hibernate, Bean Validation, Spring WebSocket (STOMP with SockJS), Spring Data Redis, Spring Boot Actuator; PostgreSQL 16; Redis 7; Flyway (`flyway-core` and `flyway-database-postgresql`); jjwt (0.12.x) for JWT; springdoc-openapi for API docs; JUnit 5, Mockito, Spring Security Test, Testcontainers (PostgreSQL module, and a generic container for Redis). Use Java records for DTOs. Avoid Lombok.

**Frontend:** React and TypeScript (strict mode); Vite; Tailwind CSS; Axios; React Router; `@stomp/stompjs` with `sockjs-client`; TanStack Query for server-state caching; `@dnd-kit` for drag and drop; `lucide-react` for icons; Vitest and React Testing Library; Playwright for end-to-end tests. No heavy component library; build a small consistent UI kit with Tailwind.

**DevOps:** Docker, Docker Compose, Git and GitHub, GitHub Actions, environment-based configuration with `.env.example` and no committed secrets.

# 4. ARCHITECTURE AND REPOSITORY LAYOUT

**Style:** one Spring Boot modular monolith, one PostgreSQL database, one Redis instance. Layered packages with thin controllers.

**Request lifecycle:** the JWT filter authenticates the user. The controller binds and validates a request DTO and calls a service. The service loads the caller's membership from PostgreSQL for the organization that owns the target resource, checks the role, runs organization-scoped queries inside a transaction, writes audit history, and after commit publishes a WebSocket event. Entities are never returned from controllers; map to response DTOs.

**Repository layout (create exactly this):**

```
collabboard/
  backend/
    pom.xml, mvnw, mvnw.cmd, Dockerfile
    src/main/java/com/collabboard/
      CollabBoardApplication.java
      config/        SecurityConfig, WebSocketConfig, RedisConfig, CorsConfig, OpenApiConfig
      controller/    Auth, Organization, Member, Invitation, Project, Task, Comment, Dashboard
      service/       Auth, Token, Organization, Member, Invitation, Project, Task, Comment, Audit, OrgAccess, Dashboard, TaskEvent
      repository/    one Spring Data interface per entity
      entity/        User, Organization, OrganizationMember (Role enum), Invitation, Project, Task, Comment, TaskHistory, RefreshToken
      dto/request/   dto/response/
      security/      JwtService, JwtAuthFilter, OrgContext, RateLimitFilter, CsrfCookieSupport
      websocket/     StompAuthInterceptor, TaskEventPublisher
      exception/     GlobalExceptionHandler, NotFoundException, ForbiddenException, ConflictException, StaleVersionException
    src/main/resources/  application.yml, application-dev.yml, application-prod.yml, application-test.yml, db/migration/V1__*.sql ...
    src/test/java/com/collabboard/  unit/, integration/, security/, websocket/
  frontend/
    package.json, vite.config.ts (dev proxy for /api and /ws), tsconfig.json, tailwind config, Dockerfile, nginx/default.conf.template (same-origin proxy)
    src/
      api/          axios client, authApi, organizationApi, memberApi, projectApi, taskApi, commentApi
      components/   ui/ (Button, Input, Modal, Badge, Avatar, Spinner, EmptyState, Toast, ...), board/, layout/
      features/     auth/, organizations/, projects/, tasks/
      hooks/        useAuth, useStompClient, useProjectEvents, useDebounce
      layouts/      AppLayout, AuthLayout
      pages/        Login, Register, AcceptInvitation, Dashboard, ProjectBoard, OrganizationSettings, NotFound
      services/     websocketService
      types/        TypeScript types mirroring backend DTOs
    tests/          unit/ (Vitest), e2e/ (Playwright)
  docs/             PROGRESS.md, architecture.md, screenshots/
  .github/workflows/ci.yml
  docker-compose.yml, docker-compose.override.yml (dev, optional), .env.example, .gitignore, README.md
```

# 5. ROLES AND PERMISSIONS

Roles are per organization. Access to a project requires membership of the **project's** organization. There are no private projects in v1. Enforce every rule below on the backend; the UI may hide controls but is never the enforcement point.

| Action | OWNER | ADMIN | MEMBER |
| --- | --- | --- | --- |
| View organization, members, projects, tasks, comments, history | yes | yes | yes |
| Rename organization, delete organization | yes | no | no |
| Transfer ownership | yes | no | no |
| Change a member's role | yes | no | no |
| Invite members | yes (as ADMIN or MEMBER) | yes (as MEMBER only) | no |
| Revoke pending invitations | yes | yes | no |
| Remove members | yes (not self while sole owner) | MEMBERs only | no (may leave the organization) |
| Create, edit, delete projects | yes | yes | no |
| Create tasks | yes | yes | yes |
| Edit or move tasks | any | any | only tasks they created or are assigned to |
| Delete tasks | any | any | only tasks they created |
| Assign tasks | any member | any member | tasks they may edit, to any organization member |
| Add comments | yes | yes | yes |
| Delete comments | any | any | own only |

Rules: every organization has **exactly one** OWNER at all times, and the database enforces this (Section 6). **Ownership transfer** runs in a single transaction (Section 8): it locks the organization row, verifies that the caller is the current OWNER and that the target is a current member of the same organization, then demotes the caller to ADMIN and promotes the target to OWNER atomically. The sole OWNER cannot leave, be removed or be demoted except through that transfer; deleting the whole organization is a separate OWNER-only action. Removing a member unassigns their tasks in that organization (and the database enforces assignee membership as well).

# 6. DATABASE (FLYWAY MIGRATIONS)

Use PostgreSQL 16 with Flyway migrations only (`spring.jpa.hibernate.ddl-auto=validate`; never `update` or `create`). All primary keys are UUIDs (`gen_random_uuid()`). Timestamps are `timestamptz`. Create these tables with these constraints:

- **users:** `id`, `name` (1-100), `email` (max 255), `password_hash`, `created_at`, `updated_at`. Unique index on `lower(email)`.
- **organizations:** `id`, `name` (1-100), `created_by` (FK users), `created_at`, `updated_at`.
- **organization\_members:** `id`, `organization_id` (FK, ON DELETE CASCADE), `user_id` (FK users, ON DELETE CASCADE), `role` (CHECK in OWNER, ADMIN, MEMBER), `joined_at`. `UNIQUE (organization_id, user_id)`. Partial unique index on `(organization_id) WHERE role = 'OWNER'` so there is never more than one owner. A deferrable, initially deferred constraint trigger on organization\_members also verifies at commit that the organization has exactly one OWNER row (skipped when the organization itself has been deleted), so an organization can never be left without an owner.
- **invitations:** `id`, `organization_id` (FK, cascade), `email`, `role` (CHECK in ADMIN, MEMBER), `token_hash` (unique), `invited_by` (FK users), `expires_at`, `accepted_at`, `revoked_at`, `created_at`. Partial unique index on `(organization_id, lower(email))` where `accepted_at IS NULL AND revoked_at IS NULL`.
- **projects:** `id`, `organization_id` (FK, cascade), `name` (1-100), `description`, `created_by`, `created_at`, `updated_at`. `UNIQUE (id, organization_id)` (target for composite foreign keys). `Case-insensitive name uniqueness within an organization is a separate expression-based unique index (see below), not a table constraint`.
- **tasks:** `id`, `organization_id`, `project_id`, `title` (1-200), `description` (max 10000), `status` (CHECK in TODO, IN\_PROGRESS, IN\_REVIEW, DONE), `priority` (CHECK in LOW, MEDIUM, HIGH, URGENT), `assigned_to` (nullable), `created_by` (FK users), `due_date` (date, nullable), `position` (double precision, ordering within a column), `version` (bigint, not null, default 0), `created_at`, `updated_at`. Composite FK `(project_id, organization_id)` references `projects(id, organization_id)` ON DELETE CASCADE. Composite FK `(organization_id, assigned_to)` references `organization_members(organization_id, user_id)` with `ON DELETE SET NULL (assigned_to)`. This guarantees that a task's assignee is a member of the task's organization at the database level. The column-list form of ON DELETE SET NULL needs PostgreSQL 15 or later (this project uses 16); it nulls only assigned\_to and leaves organization\_id untouched.
- **comments:** `id`, `task_id` (FK tasks, ON DELETE CASCADE), `author_id` (FK users), `content` (CHECK length 1 to 5000), `created_at`.
- **task\_history:** `id`, `organization_id`, `project_id`, `task_id` (plain UUID, deliberately no FK so history survives task deletion), `task_title` (snapshot), `actor_id` (FK users), `action` (CHECK in TASK\_CREATED, TASK\_UPDATED, STATUS\_CHANGED, PRIORITY\_CHANGED, ASSIGNEE\_CHANGED, DUE\_DATE\_CHANGED, TASK\_MOVED, TASK\_DELETED, COMMENT\_ADDED), `old_value`, `new_value`, `created_at`. Composite FK `(project_id, organization_id)` to projects with ON DELETE CASCADE.
- **refresh\_tokens:** `id`, `user_id` (FK users, ON DELETE CASCADE), `family_id` (uuid), `token_hash` (char(64), unique), `issued_at`, `expires_at`, `revoked_at`, `replaced_by_id`, `user_agent`.

**Expression-based and partial unique indexes.** PostgreSQL does not allow expressions inside a table-level `UNIQUE` constraint, so these must be `CREATE UNIQUE INDEX` statements in the Flyway migration:

```sql
CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email));
CREATE UNIQUE INDEX uq_projects_org_name ON projects (organization_id, lower(name));
CREATE UNIQUE INDEX uq_one_owner_per_org ON organization_members (organization_id) WHERE role = 'OWNER';
CREATE UNIQUE INDEX uq_invitations_pending ON invitations (organization_id, lower(email))
  WHERE accepted_at IS NULL AND revoked_at IS NULL;
```

**Task assignee foreign key.** Use the column-targeted `SET NULL` (PostgreSQL 15 or later) so that deleting a membership clears only `assigned_to`:

```sql
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_assignee
  FOREIGN KEY (organization_id, assigned_to)
  REFERENCES organization_members (organization_id, user_id)
  ON DELETE SET NULL (assigned_to);
```

**Exactly one owner.** The partial unique index enforces at most one OWNER. To enforce at least one, add a `DEFERRABLE INITIALLY DEFERRED` constraint trigger on `organization_members` (insert, update of role, delete) that counts the OWNER rows of the affected organization at commit and raises an exception unless the count is exactly one; skip the check if the organization row no longer exists (organization deletion). Because the unique index is checked per statement, an ownership transfer must demote the old owner first and then promote the new owner, inside one transaction.

**Pending invitations.** An invitation whose `expires_at` has passed but whose `accepted_at` and `revoked_at` are both NULL still occupies `uq_invitations_pending`. The invitation logic in Section 8 must therefore mark an expired pending invitation as revoked before inserting a replacement.

**Indexes (each justified by a query; add a short comment in the migration):** `organization_members(user_id)`; `projects(organization_id)`; `tasks(project_id, status, position)`; `tasks(project_id, assigned_to)`; `tasks(organization_id, assigned_to)`; `tasks(project_id, due_date)`; `comments(task_id, created_at)`; `task_history(project_id, created_at DESC)`; `task_history(task_id, created_at DESC)`; `refresh_tokens(user_id)`; `refresh_tokens(family_id)`; `invitations(organization_id)`. Do not index every column. If title search is slow in a measured test, add a `lower(title)` or trigram index and say so.

Write an integration test per important constraint: duplicate email (including a different letter case); duplicate project name in one organization (including a different letter case, while the same name in another organization is allowed); a second OWNER; an organization left with no OWNER at commit; assigning a user from another organization; deleting an assignee's membership (only `assigned_to` becomes NULL and `organization_id` is unchanged); a task referencing a project of another organization; replacing an expired pending invitation; and history surviving task deletion.

# 7. SECURITY REQUIREMENTS

**Passwords:** BCrypt (strength 10 or higher) via Spring's `PasswordEncoder`. Minimum length 8, validated. Never log or return password hashes. Login failures return the same generic message for unknown email and wrong password.

**Access token:** JWT signed with HS256 using a secret from environment configuration (at least 256 bits; the application must refuse to start in the `prod` profile with a missing or weak secret). Lifetime 15 minutes. Claims: subject (user id), issued-at, expiry, token type. The frontend keeps it in memory only, never in localStorage or sessionStorage.

**Refresh token:** 256-bit random value from `SecureRandom`, Base64URL encoded. Store only its SHA-256 hash in PostgreSQL. Lifetime 7 days. Deliver it in an HttpOnly cookie named `refresh_token` with `Path=/api/auth`, `Secure` in production, and `SameSite=Lax` by default (`Strict` is also acceptable; `None` with `Secure` only for a documented cross-site deployment). **Rotation must be atomic:** inside one transaction, either lock the token row (`SELECT ... FOR UPDATE`) or run a conditional update such as `UPDATE refresh_tokens SET revoked_at = now() WHERE token_hash = ? AND revoked_at IS NULL AND expires_at > now()` and continue only if exactly one row was updated. Only the request that wins may insert the replacement token (same `family_id`, `replaced_by_id` set on the old row). A concurrent request presenting the same token updates zero rows and is treated as token reuse: it receives 401 and the whole family is revoked. Document the trade-off that two browser tabs refreshing at the same instant can force a re-login; the frontend's single-flight refresh keeps this rare. Reuse detection also applies to any token that is already revoked or already rotated. Logout revokes the current token's family and clears the cookie. Expired or revoked tokens return 401. A scheduled cleanup job deletes only rows that expired or were revoked more than a few days ago, so reuse detection keeps working.

**CSRF:** Endpoints authenticated by the refresh cookie (`/api/auth/refresh`, `/api/auth/logout`) must be CSRF-protected with a double-submit scheme: the server sets a random `XSRF-TOKEN` cookie (readable by JavaScript, so not HttpOnly; `Path=/`; `Secure` in production; `SameSite=Lax` or `Strict`) and requires a matching `X-XSRF-TOKEN` header, compared in constant time. The refresh cookie itself is HttpOnly, `Secure` in production, `SameSite=Lax` or `Strict`, with `Path=/api/auth`. In addition, on these endpoints validate the `Origin` header (or the `Referer` header when `Origin` is absent) against the configured allowed origins (`CORS_ALLOWED_ORIGINS`) and reject a mismatch with 403; if both headers are absent, rely on the double-submit check alone. Because all other endpoints authenticate through the `Authorization: Bearer` header, the application is stateless and does not need CSRF tokens for them. Document this in `docs/architecture.md` and test: refresh without the CSRF header fails, with a mismatched CSRF value fails, with a foreign `Origin` fails, and with the correct header and origin succeeds.

**Tenant isolation (the most important requirement):**

1. The security layer authenticates the user and, for organization-scoped routes, resolves the caller's membership into a request-scoped `OrgContext`.
2. Every service method that touches tenant data must also authorize explicitly through `OrgAccessService` (`requireMember(orgId, userId)`, `requireRole(orgId, userId, roles...)`), using the organization that actually **owns** the resource. For `/api/projects/{id}` and `/api/tasks/{id}` routes, load the resource first, read its `organizationId`, then check the caller's membership against that. Never trust an organization ID supplied by the client when a stored one exists. Membership and role checks always read PostgreSQL; they are never answered from Redis or any other cache.
3. Repositories expose organization-aware methods (for example `findByIdAndOrganizationId`). Do not call plain `findById` for tenant entities from services.
4. Any ID in a path, query or body (project, task, member, assignee, comment, invitation) must be verified to belong to the caller's organization. A request that mixes IDs from two organizations must fail.
5. A resource that exists in another organization returns **404 Not Found** (not 403), so IDs cannot be probed.
6. The same rules apply to WebSocket subscriptions and to cached data (cache keys must include the organization and user).

**Authorization responses:** 401 for missing or invalid authentication, 403 for a member lacking the role, 404 for other-tenant or missing resources.

**Input validation and injection:** Bean Validation on all request DTOs; reject unknown enum values cleanly; use JPA or parameterized queries only (never string-concatenated SQL or JPQL). Limit page size (maximum 100). Sanitize nothing silently; validate lengths. The frontend must render user text as text (React escaping), never with `dangerouslySetInnerHTML`.

**Rate limiting:** limit login, register, refresh and invitation-accept endpoints per IP and per email (for example 10 attempts per minute), using Redis counters with TTL. If Redis is down, fall back to a small in-memory limiter and log a warning. Return 429 with a `Retry-After` header.

**Other:** configure CORS from environment variables (explicit allowed origins, credentials allowed, no wildcard with credentials); send security headers (`X-Content-Type-Options`, `X-Frame-Options`/frame-ancestors, `Referrer-Policy`); keep secrets in environment variables with `.env.example` containing placeholders only; never log tokens, passwords or full cookies; log authentication failures and important business events at INFO or WARN with a per-request correlation id in the MDC.

Do not describe the application as 'fully secure' anywhere. In the README, list what is implemented and what is out of scope.

# 8. REST API

**Conventions:** JSON; base path `/api`; plural nouns; UUID path variables; ISO-8601 dates; DTO records for all requests and responses; `201` with a `Location` header on creation; `204` on delete; centralized handling in a `@RestControllerAdvice` returning RFC 7807 `ProblemDetail` with an extra `code` field and, for validation errors, an `errors` array of `{field, message}`. Map: validation 400, unauthenticated 401, forbidden 403, not found 404, version conflict 409, duplicate or rule conflict 409, rate limit 429. Never leak stack traces or internal messages.

**Pagination and sorting:** `?page=0&size=20&sort=createdAt,desc` with a response shape `{content, page, size, totalElements, totalPages}`. Whitelist sortable fields.

**Endpoints:**

- Auth: `POST /api/auth/register`, `POST /api/auth/login` (returns access token and user; sets refresh cookie), `POST /api/auth/refresh`, `POST /api/auth/logout`, `GET /api/me`.
- Organizations: `GET /api/organizations` (those the caller belongs to), `POST /api/organizations`, `GET|PATCH|DELETE /api/organizations/{orgId}`.
- Members: `GET /api/organizations/{orgId}/members`, `PATCH /api/organizations/{orgId}/members/{memberId}` (role change or ownership transfer), `DELETE /api/organizations/{orgId}/members/{memberId}`.
- Invitations: `POST /api/organizations/{orgId}/invitations` (returns the one-time token or link once; store only the hash), `GET /api/organizations/{orgId}/invitations`, `DELETE /api/organizations/{orgId}/invitations/{invitationId}`, `POST /api/invitations/accept` (body: token; the logged-in user's email must match the invited email; expired, revoked or used tokens fail).
- Projects: `GET|POST /api/organizations/{orgId}/projects`, `GET|PATCH|DELETE /api/projects/{projectId}`.
- Tasks: `GET /api/projects/{projectId}/tasks` (filters `status`, `priority`, `assigneeId`, `q` for title search; sorting; pagination), `POST /api/projects/{projectId}/tasks`, `GET|PATCH|DELETE /api/tasks/{taskId}`, `POST /api/tasks/{taskId}/move` (body: `status`, `position`, `version`).
- Board: `GET /api/projects/{projectId}/board` returns tasks grouped by status in position order (capped per column with a documented limit).
- Collaboration: `GET|POST /api/tasks/{taskId}/comments`, `DELETE /api/comments/{commentId}`, `GET /api/tasks/{taskId}/history`, `GET /api/projects/{projectId}/activity` (paginated), `GET /api/organizations/{orgId}/dashboard` (task counts by status and priority, overdue count, my tasks, recent activity).
- Operations: `GET /actuator/health` (public, no details), OpenAPI at `/v3/api-docs` and Swagger UI in the `dev` profile only.

**Ownership transfer.** Triggered by `PATCH /api/organizations/{orgId}/members/{memberId}` with role OWNER, sent by the current OWNER. Implement it in one `@Transactional` service method: (1) lock the organization row (`SELECT ... FOR UPDATE`, for example a repository method annotated `@Lock(LockModeType.PESSIMISTIC_WRITE)`); (2) once the lock is held, re-read the caller's and the target's membership rows from PostgreSQL; (3) verify that the caller is currently the OWNER and that the target is a current member of this organization and is not the caller, otherwise respond 403 or 404 as appropriate; (4) demote the caller to ADMIN, then promote the target to OWNER, in that order, flushing between the two statements; (5) commit. Every other operation that can change an OWNER row (role change, member removal, leaving, organization deletion) takes the same organization row lock first, so these operations are serialized. A concurrent second transfer waits for the lock and then fails the OWNER check. The deferred constraint trigger from Section 6 is the last safety net. Required test: two threads transfer ownership from the same owner to two different members at the same time; exactly one succeeds and the organization ends with exactly one OWNER.

**Invitation lifecycle.** Creating an invitation for (organization, email) runs in one transaction: lock the organization row; find any pending invitation for that organization and `lower(email)` (`accepted_at IS NULL AND revoked_at IS NULL`); if it has expired, set `revoked_at = now()` and flush; if it is still valid, return 409 with code `INVITATION_PENDING` (an explicit resend action may revoke it and issue a new token); then insert the new invitation. If two requests still race, the `uq_invitations_pending` index decides: map the `DataIntegrityViolationException` to the same 409. A scheduled job also revokes expired pending invitations periodically. Accepting an invitation fails with a clear error code when the token is expired, revoked or already used, whether or not that job has run, and when the logged-in user's email does not match the invited email. Test: create an invitation, let it expire, create another for the same email (succeeds), and confirm the old token no longer works.

**Optimistic locking:** `Task` has `@Version`. Every task update and move request must include the `version` the client last saw. If it differs from the stored version, respond `409` with code `STALE_VERSION` and the current server-side task in the body so the frontend can reconcile. The same applies if Hibernate throws an optimistic-locking exception under real concurrency (map `ObjectOptimisticLockingFailureException` to the same response). Successful updates return the new version. Include a true concurrency test using two threads or two transactions.

# 9. REAL-TIME UPDATES (WEBSOCKET, STOMP, SOCKJS)

**Setup:** SockJS endpoint `/ws`; STOMP application prefix `/app`; broker destinations `/topic` and `/user`. Use the in-memory simple broker (single backend instance). Document that multi-instance fan-out would need a Redis pub/sub or external broker relay, and do not build that now.

**Authentication:** register a `ChannelInterceptor` on the client inbound channel. On `CONNECT`, read the JWT from the STOMP native header `Authorization: Bearer <token>` (never from the URL query string), validate it, set the `Principal`, and store the token expiry in the session. Reject the connection if the token is missing, invalid or expired.

**Subscription authorization:** on `SUBSCRIBE`, allow only whitelisted destinations: `/topic/projects/{projectId}` and `/user/queue/notifications`. For a project topic, load the project, take its organization, and require that the authenticated user is a member of that organization (via `OrgAccessService`); otherwise reject the subscription. Reject any other destination pattern. A user may only subscribe to their own user queue.

**Message authorization:** clients must not publish to `/topic/**` or to any destination you have not explicitly defined. Reject such `SEND` frames. All events are published by the server only.

**Lifecycle and revocation:** close a WebSocket session when its access token expires (check on a short schedule or on inbound frames); the client reconnects with a fresh token. When a member is removed from an organization or loses access, terminate that user's WebSocket sessions for that organization on a best-effort basis, and rely on the subscribe-time check for any new subscription.

**Events:** publish only **after the database transaction commits** (`@TransactionalEventListener(phase = AFTER_COMMIT)` or `TransactionSynchronization.afterCommit`). Event payload: `{eventId, type, projectId, taskId, actorId, actorName, version, task, occurredAt}` where `type` is one of TASK\_CREATED, TASK\_UPDATED, TASK\_MOVED, TASK\_DELETED, COMMENT\_ADDED, and `task` is the task response DTO (null for deletion). Never include data the project's members are not allowed to see.

**Frontend behavior:** connect after login, subscribe on board mount, unsubscribe on unmount, reconnect with exponential backoff and a fresh access token, show a connection status indicator, apply events into the TanStack Query cache (ignore an event whose `version` is not newer than the cached task), and show non-intrusive notifications such as 'Alice moved Fix login bug to Done' with a brief highlight on the affected card.

# 10. REDIS

Use Redis only where it earns its place. Use Spring's cache abstraction with `RedisCacheManager` and JSON serialization (no Java native serialization).

| What | Key | TTL | Invalidation |
| --- | --- | --- | --- |
| Organization dashboard statistics (organization-wide aggregates) | `dashboard:{orgId}` | 30 s | Evict after commit on any task or project change in that organization |
| Rate-limit counters | `rate:{scope}:{key}` | window length | Expire naturally |

**Not cached in the initial implementation:** organization membership, roles, the list of a user's organizations, and any other authorization decision. Every security-sensitive operation reads PostgreSQL (a membership lookup is one indexed query on `organization_members(organization_id, user_id)`). The dashboard endpoint verifies membership in PostgreSQL first and only then returns cached organization-wide statistics; per-user data such as 'my tasks' is not cached. Membership caching may be revisited later only with reliable invalidation (evict after commit on every membership change), a short TTL, and tests proving that revocation takes effect immediately. Also do **not** cache task lists, comments or anything that changes on every interaction. Refresh tokens never live in Redis.

**Outage behavior:** install a `CacheErrorHandler` so a Redis failure is logged and the request falls through to PostgreSQL. The application must keep working with Redis stopped. Write a test for this.

**Measurement:** add a test or a small documented check (for example a Hibernate statistics query counter) proving that a repeated dashboard statistics read is served from cache. Do not publish latency or throughput numbers in the README unless you actually measured them, and then state the method and environment.

# 11. FRONTEND REQUIREMENTS

**Auth handling:** keep the access token in memory only. Use one Axios instance with `withCredentials: true` and a request interceptor adding `Authorization: Bearer`. On a 401, perform a **single-flight** refresh (concurrent requests wait for one `POST /api/auth/refresh`, sending the `X-XSRF-TOKEN` header read from the `XSRF-TOKEN` cookie), then retry the original request once; if refresh fails, clear state and redirect to login. On app start, attempt a refresh to restore the session and show a loading screen meanwhile. Never store tokens in localStorage or sessionStorage. Storing only the last active organization id in localStorage is acceptable.

**Routes:** public `/login`, `/register`, `/invite/accept?token=`; protected `/` (redirects to the active organization), `/orgs/:orgId` (dashboard), `/orgs/:orgId/projects/:projectId` (board), `/orgs/:orgId/settings`, and a not-found page. A user who navigates to another organization's resource must see a clean not-found state.

**Layout:** left sidebar with logo, **organization switcher**, navigation (Dashboard, project list, Settings) and a create-organization action; top bar with a connection indicator, a real-time notifications bell (count of unseen updates from other users), and a user menu with logout. On small screens the sidebar becomes a drawer.

**Dashboard:** statistic cards (tasks by status, overdue, assigned to me), project cards with a create-project modal (ADMIN and OWNER only), and a recent activity feed.

**Board:** four columns (TODO, IN\_PROGRESS, IN\_REVIEW, DONE) with counts and an add-task action; cards show title, priority badge, assignee avatar, due date (overdue styling); a filter bar with debounced title search, priority and assignee filters and sorting; drag and drop with `@dnd-kit` including keyboard support. Moves update the UI optimistically, call `POST /api/tasks/{id}/move` with the version, and roll back with a clear message on failure. On a 409, refetch the task and tell the user it changed.

**Task detail panel (side panel or modal):** editable title, description, status, priority, assignee (organization members only), due date; Save sends the version. On `STALE_VERSION`, show a conflict dialog presenting the server's current values and your edits, with 'keep mine' (resubmit against the new version) and 'use theirs' actions. Include the comments thread (add, delete if permitted) and an activity timeline of that task's history.

**Organization settings:** members table with role selector and remove action, each shown only when the caller is permitted; an invite form (email and role) that displays the one-time invitation link with a copy button; pending invitations with revoke; rename and delete organization (type the name to confirm); ownership transfer with a confirmation step.

**States and quality:** skeleton or spinner loading states, meaningful empty states with a call to action, inline form validation messages, toast notifications for success and failure, buttons disabled while a request is pending, an error boundary, and no raw error text. Use TypeScript strict mode with types mirroring the backend DTOs in `src/types/` and no `any`. Keep the design consistent: Tailwind design tokens, one accent color on a neutral palette, a system sans-serif font stack, a consistent spacing and radius scale, visible focus rings, accessible labels and roles. Keep animation to subtle transitions.

**Same-origin networking:** the browser only calls relative URLs: REST under `/api` and the SockJS/STOMP endpoint under `/ws`. No backend URL is embedded in the build, because `VITE_*` variables are fixed at build time and cannot be changed in a running container. In development, `vite.config.ts` proxies `/api` and `/ws` (with `ws: true`) to the backend on `http://localhost:8080`; in Docker, nginx proxies the same paths (Section 13). Cookie-based refresh works unchanged because the page and the API share one origin.

# 12. TESTING REQUIREMENTS

Write meaningful tests; do not chase a coverage percentage. Every test below must exist and pass before the project is called complete.

**Backend unit tests (JUnit 5 and Mockito):** permission rules for every row of the Section 5 matrix; refresh-token rotation and reuse logic; ownership transfer and last-owner protection; audit history creation for each action.

**Backend integration tests (Testcontainers with real PostgreSQL 16 and Redis 7):**

- Flyway applies cleanly and Hibernate `validate` passes.
- Constraints: duplicate email, second OWNER, assignee from another organization, task referencing another organization's project, history surviving task deletion.
- **Authentication:** successful registration, duplicate email, weak password, successful login, wrong password, unknown email (same response), missing token, expired token, tampered token.
- **Refresh tokens:** rotation works, reusing a rotated token revokes the family, expired and revoked tokens are rejected, logout revokes, refresh without the CSRF header is rejected, the stored value is a hash and not the raw token.
- **RBAC:** OWNER, ADMIN and MEMBER behaviors across organization, member, invitation, project, task and comment operations.
- **Tenant isolation (highest priority):** with users in Organization A and Organization B, prove A cannot read, update or delete B's organization, members, invitations, projects, tasks, comments, history, board, dashboard or activity, including by guessing or substituting IDs, mixing IDs from two organizations in one request, assigning a user from another organization, and moving a task to another project. Each returns 404 (or 400 for invalid body references) and never leaks data.
- **Invitations:** expired, revoked, reused and wrong-email tokens fail; accepted invitation creates membership.
- **Optimistic locking:** a stale version yields 409 with current state; a genuinely concurrent test with two threads and a latch where exactly one update succeeds.
- **Querying:** pagination limits, filtering, sorting whitelist, title search.
- **Caching:** dashboard statistics are served from cache and evicted after task or project changes; behavior with Redis stopped; and authorization is never cached (a membership removal or role change takes effect on the very next request).
- **Rate limiting:** exceeding the limit returns 429.
- **WebSocket (STOMP test client):** connect without a token is rejected; connect with an expired or invalid token is rejected; subscribing to another organization's project is rejected; an authorized member receives events after commit; a client SEND to a topic is rejected; a removed member stops receiving events.

**Additional mandatory backend integration tests (do not skip any):** (1) concurrent refresh: two simultaneous refresh requests with the same token, exactly one rotates it and the other gets 401; (2) concurrent ownership transfer: two simultaneous transfers from the same owner, exactly one succeeds and the organization has exactly one OWNER afterward; (3) sole-owner protection: the sole OWNER cannot leave, be removed or be demoted outside a transfer; (4) case-insensitive project name uniqueness within an organization, with the same name allowed in another organization; (5) invitation replacement: after an invitation expires, a new invitation for the same email succeeds and the expired token no longer works, and two simultaneous invitation requests produce one invitation and one 409; (6) CSRF and Origin checks on refresh and logout: a missing or mismatched `X-XSRF-TOKEN` and a foreign `Origin` are rejected; (7) authorization is never cached: after a member is removed or demoted, the very next request is denied; (8) deleting an assignee's membership clears only `assigned_to`.

**Frontend tests (Vitest and React Testing Library):** login and register forms and validation; the Axios single-flight refresh behavior; protected-route redirects; board rendering and card display; the conflict dialog; permission-based UI (controls hidden or disabled for MEMBER); empty, loading and error states.

**End-to-end tests (Playwright):**

1. Register, create organization, create project, create task, drag it to another column, reload, and verify the status persisted.
2. Two browser contexts as two users in one organization: one moves a task and the other sees it without refreshing.
3. Invite flow: the owner creates an invitation, a second user accepts it and sees the organization.
4. Cross-tenant: a user opening another organization's project URL gets a not-found state.

Fix flaky tests at the root cause; do not paper over them with blind retries. Configure JaCoCo for the backend if convenient, and report the actual figure only if you ran it.

# 13. DOCKER, CI, CONFIGURATION, OBSERVABILITY

**Docker and same-origin networking:** backend Dockerfile (multi-stage: Maven build, then a Java 21 JRE image, running as a non-root user). Frontend Dockerfile (multi-stage: Node build, then nginx serving the static SPA with history fallback). The browser talks only to nginx: nginx proxies `/api` and `/ws` to the Spring Boot backend, including the WebSocket upgrade for `/ws` (`proxy_http_version 1.1`, `Upgrade` and `Connection` headers, and a long read timeout), and forwards `Host` and `X-Forwarded-For`, `X-Forwarded-Proto` and `X-Forwarded-Host`. The backend address is a runtime setting: use nginx's template mechanism (`/etc/nginx/templates/default.conf.template` with a `BACKEND_URL` variable, default `http://backend:8080`) so it can change without rebuilding the image. Do **not** put the API or WebSocket URL in any `VITE_*` variable: Vite embeds those at build time, and changing an environment variable in a running container does not change an already-built frontend. Application code uses relative URLs only. For local development, `vite.config.ts` proxies `/api` and `/ws` (`ws: true`) to `http://localhost:8080`. Configure Spring with `server.forward-headers-strategy=framework` so `Secure` cookies and scheme detection work behind the proxy, and list the public origins (for example `http://localhost:3000` and `http://localhost:5173`) in `CORS_ALLOWED_ORIGINS`, which the Origin check in Section 7 also uses. `docker-compose.yml` runs `postgres:16` (volume, healthcheck), `redis:7` (healthcheck), `backend` (waits for healthy dependencies) and `frontend` (nginx, published on one port). `docker compose up --build` must start the whole application locally. Also document the faster development workflow: start only Postgres and Redis with Docker and run the backend and frontend locally with the Vite proxy.

**Configuration:** Spring profiles `dev`, `test` and `prod`. Commit `.env.example` with placeholders only: `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `JWT_SECRET`, `JWT_ACCESS_TTL_MINUTES`, `REFRESH_TTL_DAYS`, `COOKIE_SECURE`, `COOKIE_SAMESITE`, `CORS_ALLOWED_ORIGINS`, `REDIS_HOST`, `REDIS_PORT`, `SPRING_PROFILES_ACTIVE` and `BACKEND_URL` (the nginx upstream, read at runtime). There are no `VITE_` variables for API or WebSocket URLs. The real `.env` is git-ignored. The README must show the PowerShell command to copy `.env.example` to `.env` and how to generate a strong JWT secret.

**GitHub Actions (`.github/workflows/ci.yml`)** on push and pull request: (1) backend job with Java 21 (Temurin), Maven cache, `./mvnw -B verify` (Testcontainers works on GitHub-hosted Ubuntu runners); (2) frontend job with Node (current LTS), `npm ci`, lint, `npm test`, `npm run build`; (3) end-to-end job that starts Docker Compose, installs Playwright browsers, runs the E2E tests and uploads the report as an artifact on failure; (4) Docker image build check. Do not add deployment steps until the application is stable; document manual deployment instead (see Section 14). Never invent a deployment URL.

**Observability:** Actuator `health` (including database and Redis status, minimal details when unauthenticated) and `info`; structured log lines with a per-request correlation id; log authentication failures, rate-limit hits, role changes, token-reuse detection and errors; never log secrets. Add a scheduled job that deletes expired refresh tokens and expired invitations.

# 14. DEVELOPMENT PHASES

Execute the phases in order. Each phase ends with a build, the relevant tests, a Docker Compose check (from Phase 1), an update to `docs/PROGRESS.md`, and a commit. Each backend feature ships with the frontend slice that uses it, so the two stay integrated. Do not start a phase while the previous one is broken.

**Phase 0: Inspect and plan.** Inspect the repository and tools (Section 1, rule 1). Initialize Git and `.gitignore`. Create `docs/PROGRESS.md` and a first `docs/architecture.md` from Sections 4 to 10. *Exit:* environment report recorded.

**Phase 1: Project setup.** Create the Maven backend (Spring Boot, Maven Wrapper, Actuator health), the Vite React TypeScript Tailwind frontend, Dockerfiles, `docker-compose.yml`, `.env.example` and profiles. *Verify:* backend test and build, frontend build, `docker compose up --build`, health endpoint returns UP, frontend loads. *Exit:* all services start together.

**Phase 2: Database.** Write the Flyway migrations (Section 6), entities with correct relationships and enums, repositories, and the Testcontainers base test class. *Verify:* migrations apply to a clean database, Hibernate validates, constraint tests pass.

**Phase 3: Authentication.** Registration, login, JWT, rotating refresh tokens in PostgreSQL, cookie and CSRF handling, logout, `GET /api/me`, global exception handling, rate-limiting hook (in-memory fallback first). Frontend: login and register pages, Axios client with single-flight refresh, session restore on start, protected routes. *Verify:* every authentication and refresh-token test in Section 12.

**Phase 4: Organizations, members, invitations, RBAC, tenant isolation.** Backend per Sections 5 and 7. Frontend: organization creation, organization switcher, members and invitations settings, accept-invitation page. *Verify:* RBAC matrix tests and the full tenant-isolation suite. This phase is not complete until cross-tenant access is demonstrably impossible by ID manipulation.

**Phase 5: Projects and tasks.** Project and task CRUD, assignment (with organization membership validation), status, priority, due date, search, filtering, sorting, pagination, board endpoint. Frontend: project list, dashboard skeleton, Kanban board (without drag), task create and edit. *Verify:* API tests, constraint tests, frontend tests.

**Phase 6: Optimistic locking and drag and drop.** `@Version`, version-carrying updates, `STALE_VERSION` responses with current state, the move endpoint with `position`, drag and drop with optimistic UI and rollback, the conflict dialog. *Verify:* stale-update test and the two-thread concurrency test.

**Phase 7: Redis.** Caching per Section 10, `CacheErrorHandler`, Redis-backed rate limiting with fallback. *Verify:* cache-hit, eviction and Redis-down tests.

**Phase 8: Comments and audit history.** Comments, history written in the same transaction as each change, project activity and dashboard activity feed. Frontend: comments thread, task history timeline, activity feed. *Verify:* each action produces the right history record; history survives task deletion.

**Phase 9: WebSockets.** Secure STOMP per Section 9, after-commit event publishing, frontend client with reconnect, cache updates, notification indicators. *Verify:* all WebSocket tests in Section 12, and a manual two-browser check noted in `docs/PROGRESS.md`.

**Phase 10: Frontend polish.** Complete the UI to Section 11: responsive layout and drawer, consistent UI kit, loading, empty, success and error states everywhere, accessibility pass, permission-aware controls. *Verify:* frontend tests and a production build with no TypeScript errors or lint errors.

**Phase 11: Test completion.** Close gaps against Section 12 and add the Playwright end-to-end tests. *Verify:* run the entire backend, frontend and end-to-end suites and record the actual results.

**Phase 12: Docker hardening and CI.** Non-root images, healthchecks, clean `docker compose down -v` then `up --build` from scratch, and the GitHub Actions workflow in Section 13. You cannot run GitHub Actions locally: validate the YAML carefully, run the same commands locally, and mark CI as 'not yet executed on GitHub' in the report.

**Phase 13: Deployment documentation.** Write `docs/deployment.md` for a free or low-cost setup (for example a container host for the backend, a managed PostgreSQL, a Redis-compatible managed service, and a static host or the nginx image for the frontend). Cover environment variables, the `prod` profile, cookie and CORS settings for same-site versus cross-site hosting, and a post-deploy smoke-test checklist. You cannot deploy without my credentials: do not claim deployment and do not invent URLs; list the manual steps for me.

**Phase 14: Documentation and final review.** Complete the README and `docs/architecture.md` (Section 15), capture real screenshots from the running application into `docs/screenshots/` (use a Playwright script), re-run every test suite and the Docker Compose cold start, and produce the final report (Section 16).

**Windows PowerShell command reference (put this in the README and keep it accurate):**

```
Copy-Item .env.example .env
$bytes = New-Object byte[] 48; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes); [Convert]::ToBase64String($bytes)
docker compose up --build
docker compose up -d postgres redis
docker compose down -v
Invoke-RestMethod http://localhost:8080/actuator/health
Push-Location backend; ./mvnw.cmd -B verify; Pop-Location
Push-Location backend; ./mvnw.cmd spring-boot:run; Pop-Location
npm --prefix frontend ci
npm --prefix frontend run dev
npm --prefix frontend test
npm --prefix frontend run build
npm --prefix frontend run e2e
```

# 15. DOCUMENTATION REQUIREMENTS

**README.md** must contain, accurately and without exaggeration: project overview and problem statement; feature list (only what is implemented and tested); architecture diagram and request lifecycle; tech stack with the reason for each choice; database design with an ER diagram (Mermaid or ASCII) and the key constraints; API overview with a link to the OpenAPI docs; authentication flow (access token, refresh rotation, reuse detection, CSRF); multi-tenancy and RBAC approach; optimistic locking explanation; Redis usage and failure behavior; WebSocket architecture and security; testing strategy with the commands to run each suite; Docker and local setup for Windows PowerShell (full setup from a clean machine); CI description; deployment notes pointing to `docs/deployment.md`; screenshots (real ones only; if none could be captured, say so); a **Known limitations** section; future improvements; lessons learned (only real ones).

**docs/architecture.md** must explain each major design decision and the alternatives considered (for example: modular monolith versus microservices, refresh tokens in PostgreSQL versus Redis, optimistic versus pessimistic locking, SockJS and STOMP with an in-memory broker, 404 versus 403 across tenants).

Do not add badges, metrics or claims that are not real. Mention test counts or coverage only if you actually measured them.

# 16. COMPLETION CRITERIA AND FINAL REPORT

The project is complete only when all of the following are true and verified by commands you actually ran:

1. Every feature in Section 2 is implemented and reachable from the UI.
2. `./mvnw.cmd -B verify` passes with all backend unit and integration tests, including tenant isolation, authentication failure, refresh-token reuse, concurrent update, cache outage, and unauthorized WebSocket subscription tests.
3. Frontend lint, unit tests and production build pass.
4. Playwright end-to-end tests pass against the Docker Compose stack.
5. `docker compose down -v` followed by `docker compose up --build` starts the whole application from scratch and `/actuator/health` is UP.
6. No secrets are committed; `.env.example` is complete; `git status` is clean after the final commit.
7. README, `docs/architecture.md`, `docs/deployment.md` and `docs/PROGRESS.md` are accurate and match the code.

**Final report** (your last message): (a) features implemented, mapped to Section 2; (b) the exact commands you ran and what they actually reported (pass and fail counts as printed); (c) anything unverified or skipped, and why; (d) known limitations; (e) manual steps I must do (push to GitHub to run CI, supply deployment credentials, review screenshots); (f) suggested next improvements. If any criterion above is not met, say so explicitly instead of declaring completion.

# 17. HARD PROHIBITIONS

- Do not claim a feature, test or deployment that does not exist or was not run.
- Do not invent performance numbers, coverage, test counts, screenshots or URLs.
- Do not skip, delete, weaken or mock-away a test to make it pass; do not disable security to pass tests.
- Do not store tokens in localStorage or sessionStorage; do not log secrets; do not commit secrets.
- Do not add microservices, Kafka, Kubernetes, GraphQL, Elasticsearch or other unrequested infrastructure.
- Do not return JPA entities from controllers; do not use plain `findById` for tenant data in services.
- Do not silently change the architecture: if a requirement conflicts with reality (for example a library incompatibility), pick the simplest compliant alternative and record the decision in `docs/PROGRESS.md`.
- Do not stop after writing a plan or a skeleton. Keep going phase by phase until Section 16 is satisfied or you hit a blocker that truly requires my input, in which case state exactly what you need.

**Begin now with Phase 0.**

**END CODEX PROMPT**

---

## Before you run it

- Install and start Docker Desktop, JDK 21 and Node.js LTS first, so Codex can build and run containers and tests itself.
- Start from a fresh Git repository so the history reflects one commit per phase.
- Expect to review after Phase 4 (tenant isolation) and Phase 9 (WebSockets) in particular; those are the two areas an interviewer will probe hardest.
- Run the final test suites yourself on your machine before you list any of this on a resume.
