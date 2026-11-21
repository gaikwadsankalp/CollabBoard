# CollabBoard: Revised Plan and Codex Master Prompt

*Part A is the corrected Phase 0 plan. Part B is the ready-to-paste master prompt for OpenAI Codex.*

## Part A: Revised Phase 0 Plan

### A1. What changed from the first plan

| # | Area | Original | Revised |
| --- | --- | --- | --- |
| 1 | Tenant isolation | JWT filter plus a TenantContext resolved per request | The filter only establishes who the user is and which organization they are acting in. Every service method re-checks membership and role, and every repository query on tenant data is scoped by organization, so changing an ID in a URL or body cannot reach another tenant's data |
| 2 | Refresh tokens | Redis-side session state | Stored in PostgreSQL as SHA-256 hashes with rotation, expiry, revocation and reuse detection. Redis is reserved for caching and TTL counters |
| 3 | WebSocket security | JWT checked at handshake | STOMP CONNECT is authenticated, every SUBSCRIBE is authorized against project membership, clients cannot publish to broadcast destinations, and sessions end when the access token expires |
| 4 | Database integrity | Basic FKs and indexes | Composite foreign keys so a task's assignee must belong to the task's organization, unique constraints, CHECK constraints on enums, and an index for each real query path |
| 5 | Auth security | JWTs held by the client | Access token (15 min) kept in memory only. Refresh token in an HttpOnly, Secure, SameSite cookie scoped to /api/auth, with CSRF protection on cookie-authenticated endpoints |
| 6 | Testing | Auth, RBAC, tenancy, locking | Adds unauthorized WebSocket subscription tests, refresh-token reuse tests, composite-FK integrity tests, cache-outage tests and cross-tenant ID-manipulation tests |
| 7 | Scope additions | None | Organization invitations (token link, no email service needed), a `position` column for drag-and-drop ordering, and real-time update indicators in the UI |

### A2. Architecture

Still a **modular monolith**: one Spring Boot application, one PostgreSQL database, one Redis instance. No microservices, Kafka, Kubernetes or Elasticsearch.

```
Browser (React + TypeScript)
  |  REST (Bearer access token)     |  STOMP over SockJS (JWT in CONNECT)
  v                                 v
+---------------------------------------------------------------+
| Spring Boot modular monolith                                  |
|  Security filter chain -> authenticates user, sets context    |
|  Controllers (thin)    -> DTOs, input validation              |
|  Services              -> @Transactional, authorization,      |
|                           tenant scoping, audit, events       |
|  Repositories (JPA)    -> organization-scoped queries only    |
|  WebSocket layer       -> CONNECT / SUBSCRIBE interceptors    |
+----------------------+------------------+---------------------+
                       |                  |
                  PostgreSQL            Redis
        (source of truth, refresh     (cache + TTL counters,
         tokens, audit history)        optional at runtime)
```

**Request lifecycle:** JWT filter validates the access token and sets the authenticated user. The controller binds and validates the DTO and calls a service. The service loads the caller's membership from PostgreSQL for the organization that owns the target resource, checks the role, runs the scoped query inside a transaction, writes audit history, and (after commit) publishes a WebSocket event.

### A3. Tenant isolation model

- **Layer 1, identity:** Spring Security authenticates the user from the JWT. For org-scoped routes it resolves the caller's membership (organization, role) and exposes it as a request-scoped `OrgContext`.
- **Layer 2, services:** Every service method that touches tenant data calls `OrgAccessService` (`requireMember`, `requireRole`) with the organization that **owns the resource**, not the organization the client claims. Membership and role are always read from PostgreSQL, never from a cache. For `/api/projects/{id}/...` routes the service loads the project first, takes `project.organizationId`, and checks membership against that.
- **Layer 3, repositories:** Tenant data is only fetched with organization-aware methods such as `findByIdAndOrganizationId`. Plain `findById` on tenant entities is not used in services.
- **Layer 4, database:** Composite foreign keys keep child rows in the same organization as their parents.
- **Cross-tenant response:** A resource in another organization returns **404**, not 403, so IDs cannot be probed for existence.
- Optional hardening if time allows: PostgreSQL row-level security as an extra safety net.

### A4. Authentication model

- **Access token:** JWT, 15 minutes, returned in the JSON body, held in JavaScript memory only (never localStorage or sessionStorage).
- **Refresh token:** 256-bit random opaque value, stored in PostgreSQL as a SHA-256 hash, 7-day expiry, delivered as an HttpOnly cookie (`Secure` in production, `SameSite=Lax` or `Strict` per environment, `Path=/api/auth`).
- **Rotation:** Each `/api/auth/refresh` atomically revokes the presented token and issues a new one in the same token family. Rotation uses a row lock or a conditional update that only one request can win, so two simultaneous refreshes cannot both rotate the same token.
- **Reuse detection:** Presenting an already-rotated or revoked token revokes the whole family and forces re-login.
- **Logout:** Revokes the current token (or family) and clears the cookie.
- **Page reload:** The SPA calls `/api/auth/refresh` on startup to obtain a fresh access token.
- **CSRF:** Only cookie-authenticated endpoints (`/api/auth/refresh`, `/api/auth/logout`) need CSRF protection; use a double-submit token (readable `XSRF-TOKEN` cookie plus `X-XSRF-TOKEN` header). All other endpoints use the Authorization header and are not CSRF-exposed. The refresh and logout endpoints also validate the Origin (or Referer) header against the allowed origins.
- **Passwords:** BCrypt. Rate limiting on login, register and refresh (Redis counters, with an in-memory fallback if Redis is down).

### A5. WebSocket security

- SockJS endpoint `/ws`, STOMP broker with prefixes `/topic` (server to clients) and `/app` (client to server).
- A `ChannelInterceptor` authenticates the JWT from the STOMP CONNECT frame and rejects the connection otherwise.
- On SUBSCRIBE to `/topic/projects/{projectId}` it checks that the user is a member of the project's organization. Unauthorized subscriptions are rejected.
- Clients are not allowed to SEND to `/topic/**`. Only the server publishes events, and only after the database transaction commits.
- Sessions are closed when the access token expires; the client reconnects with a fresh token.

### A6. Database design

```
users 1--N organization_members N--1 organizations
organizations 1--N projects 1--N tasks 1--N comments
organizations 1--N invitations
projects 1--N task_history (task_id kept after task deletion)
users 1--N refresh_tokens
```

All primary keys are UUIDs. Key integrity rules:

- `organization_members`: `UNIQUE (organization_id, user_id)`; CHECK on role; a partial unique index allowing at most one OWNER per organization, plus a deferred constraint trigger that checks at commit that the organization has exactly one OWNER.
- `projects`: `UNIQUE (id, organization_id)` so children can reference both, and a separate expression-based unique index on (organization\_id, lower(name)) for case-insensitive project names.
- `tasks`: carries `organization_id`; composite FK `(project_id, organization_id)` to projects; composite FK `(organization_id, assigned_to)` to `organization_members(organization_id, user_id)` with `ON DELETE SET NULL (assigned_to)`, so an assignee must be a member of the same organization. CHECK constraints on `status` and `priority`; `version` for optimistic locking; `position` for column ordering.
- `invitations`: hashed token, expiry, accepted and revoked timestamps; one pending invitation per (organization, email); an expired pending invitation is marked revoked before a replacement is created.
- `refresh_tokens`: unique `token_hash`, `family_id`, `expires_at`, `revoked_at`, `replaced_by_id`.
- `users.email`: unique on `lower(email)`.

Indexes (each tied to a query): `organization_members(user_id)` for the organization switcher; `projects(organization_id)`; `tasks(project_id, status, position)` for board columns; `tasks(project_id, assigned_to)`; `tasks(organization_id, assigned_to)` for My Tasks; `tasks(project_id, due_date)`; a trigram or `lower(title)` index for title search if measured as needed; `comments(task_id, created_at)`; `task_history(project_id, created_at DESC)` and `task_history(task_id, created_at DESC)`; `refresh_tokens(user_id)` and `refresh_tokens(family_id)`; `invitations(token_hash)`.

### A7. API roadmap

**Auth:** `POST /api/auth/register`, `login`, `refresh`, `logout`, and `GET /api/me`.

**Organizations:** `GET /api/organizations` (mine), `POST /api/organizations`, `GET|PATCH|DELETE /api/organizations/{orgId}`.

**Members and invitations:** `GET /api/organizations/{orgId}/members`, `PATCH .../members/{memberId}` (role), `DELETE .../members/{memberId}`, `POST .../invitations`, `GET .../invitations`, `DELETE .../invitations/{id}`, `POST /api/invitations/accept`.

**Projects:** `GET|POST /api/organizations/{orgId}/projects`, `GET|PATCH|DELETE /api/projects/{projectId}`.

**Tasks:** `GET /api/projects/{projectId}/tasks` (filters: status, priority, assignee, q; sort; page and size), `POST /api/projects/{projectId}/tasks`, `GET|PATCH|DELETE /api/tasks/{taskId}`, `POST /api/tasks/{taskId}/move` (status and position, requires version).

**Collaboration:** `GET|POST /api/tasks/{taskId}/comments`, `GET /api/tasks/{taskId}/history`, `GET /api/projects/{projectId}/activity`, `GET /api/organizations/{orgId}/dashboard`.

**Operations:** `GET /actuator/health`, OpenAPI docs at `/swagger-ui.html` (dev profile).

### A8. Redis usage (kept small and justified)

- Cache dashboard statistics (`dashboard:{orgId}`, 30 s TTL), evicted after commit on any task or project change in that organization. The endpoint still checks membership in PostgreSQL before serving cached data.
- Rate-limit counters with TTL.
- Not cached in the initial implementation: organization membership, roles, or any other authorization decision. Every security-sensitive operation reads PostgreSQL. Membership caching may be added later only with reliable invalidation and tests proving that revocation takes effect immediately.
- If Redis is unavailable, the app falls back to the database and keeps working. Refresh tokens never depend on Redis.

### A9. Folder structure

```
collabboard/
  backend/
    pom.xml
    src/main/java/com/collabboard/
      config/        Security, WebSocket, Redis, Cors, OpenApi
      controller/    Auth, Organization, Member, Invitation, Project, Task, Comment, Dashboard
      service/       Auth, Token, Organization, Member, Invitation, Project, Task, Comment, Audit, OrgAccess, Dashboard
      repository/    one Spring Data interface per entity
      entity/        User, Organization, OrganizationMember, Invitation, Project, Task, Comment, TaskHistory, RefreshToken
      dto/request/   dto/response/
      security/      JwtService, JwtAuthFilter, OrgContext, RateLimitFilter
      websocket/     StompAuthInterceptor, TaskEventPublisher
      exception/     GlobalExceptionHandler and domain exceptions
    src/main/resources/  application.yml, application-dev.yml, application-prod.yml, db/migration/V1..Vn
    src/test/java/com/collabboard/  unit/, integration/, security/, websocket/
  frontend/
    src/
      api/  components/(ui, board, layout)  features/(auth, organizations, projects, tasks)
      hooks/  pages/  layouts/  services/ (websocket)  types/
    tests/ (unit and e2e)
  docs/    PROGRESS.md, architecture.md, screenshots/
  .github/workflows/ci.yml
  docker-compose.yml   .env.example   README.md
```

### A10. Development roadmap

| Phase | Content | Est. |
| --- | --- | --- |
| 0 | Planning (this document) | done |
| 1 | Repo setup, Spring Boot, Vite, Docker Compose skeleton, health endpoint | 1-2 days |
| 2 | Flyway schema, entities, repositories, constraint tests | 2-3 days |
| 3 | Auth: register, login, JWT, rotating refresh cookies, CSRF, logout | 3-4 days |
| 4 | Organizations, members, invitations, RBAC, tenant isolation tests | 4-5 days |
| 5 | Projects and tasks: CRUD, assignment, filtering, sorting, pagination | 4-5 days |
| 6 | Optimistic locking and conflict handling | 2 days |
| 7 | Redis caching and rate limiting | 2 days |
| 8 | Comments and audit history | 2 days |
| 9 | Secure WebSockets and real-time updates | 3-4 days |
| 10 | Frontend polish: Kanban, task panel, settings, states | 5-6 days |
| 11 | Test completion, including Playwright E2E | 3-4 days |
| 12 | Docker Compose hardening and GitHub Actions CI | 2-3 days |
| 13 | Deployment configuration and docs | 1-2 days |
| 14 | README, screenshots, final review | 1-2 days |

### A11. Milestones

- **M1:** `docker compose up --build` starts Postgres, Redis, backend and frontend; `/actuator/health` is UP.
- **M2:** Register, login, refresh (with rotation), logout all work; reusing an old refresh token is rejected and revokes the family.
- **M3:** Tests prove a user in Organization A cannot read, change or delete anything in Organization B by changing IDs.
- **M4:** Task CRUD, filters, sorting and pagination work through the API.
- **M5:** Two concurrent updates to one task: one succeeds, one gets `409` with the current state.
- **M6:** An unauthorized STOMP subscription is rejected in a test; two browsers see live updates.
- **M7:** Playwright E2E, backend tests and frontend tests are green locally and in CI.
- **M8:** README is accurate, with real screenshots and honest known limitations.

### A12. Honest trade-offs

- Projects are visible to every organization member (no private projects in v1).
- Invitations produce a copyable link; sending email is out of scope.
- A single backend instance is assumed for WebSockets. Redis pub/sub for multi-instance fan-out is documented as future work.
- Cross-site cookie deployment (frontend and backend on different domains) needs `SameSite=None; Secure`; the prompt requires documenting and testing the chosen setup.

---

## 
