# CollabBoard architecture

This document describes the implemented application and its local and production request paths. The master prompt records the original requirements.

## Deployment and request path

The React and strict TypeScript SPA uses relative URLs. Vite in development and nginx in Compose proxy REST under `/api` and SockJS under `/ws`, including WebSocket upgrades. nginx reads its upstream from `BACKEND_URL` at runtime. A single browser origin keeps cookie scope and origin validation consistent. The backend honors forwarded headers from its trusted proxy.

```text
Browser -> Vite or nginx -> Spring Boot modular monolith -> PostgreSQL 16
                                   |                    -> Redis 7
                                   +-> STOMP broker -> subscribed browsers
```

One Java 21 / Spring Boot 3.x application owns the transaction that changes a task and writes its history. Splitting those responsibilities into microservices would require coordination across services. Keep Maven Wrapper and layered packages under backend/, the Vite app and tests under frontend/, and Compose at the repository root. The repository includes build manifests, Dockerfiles and dev/test/prod profiles. Flyway owns schema changes and Hibernate validates the result.

## Identity and tenant access

The JWT filter authenticates the user. Controllers validate request records and return response DTOs. For each tenant operation the service checks current membership and role through OrgAccessService in PostgreSQL. For an ID-only route, resolve the stored owner organization with a caller-membership-scoped projection, then use an organization-scoped repository operation. Check every related ID against the same organization. This reconciles resource-first authorization with the prohibition on plain tenant findById calls. Cross-tenant and missing resources both return 404 to conceal existence. A known member with insufficient privileges receives 403.

Projects are visible to all organization members. Any member can create tasks and comments. A MEMBER can edit, move and assign tasks they created or are assigned to, delete tasks they created and delete their own comments. ADMIN and OWNER manage projects and any task or comment. ADMIN can invite or remove MEMBERs and revoke invitations. OWNER can also invite ADMINs, change roles, transfer ownership and rename or delete the organization. The sole OWNER can leave only after transfer. Section 5 supplies the complete permission matrix.

Passwords use BCrypt. A 15-minute HS256 access JWT stays in memory. On reload the SPA restores the session by refreshing. PostgreSQL stores SHA-256 hashes of random 256-bit refresh tokens with a seven-day lifetime. PostgreSQL gives rotation, replacement and revocation one durable transaction independent of Redis availability. Lock or conditionally consume the old row before inserting the replacement. Reuse revokes the family, and that revocation must commit even when the response is 401. Concurrent refreshes can force re-login across tabs. Axios coalesces refreshes within one client and retries each waiting request once. Logout revokes the family and clears the cookie.

The refresh cookie is HttpOnly, scoped to /api/auth, Secure in production and SameSite=Lax by default. Refresh and logout require the readable root-scoped XSRF-TOKEN cookie and a constant-time match with the X-XSRF-TOKEN header. Check Origin, falling back to Referer, against configured allowed origins. If both are absent, the double-submit check still applies. Other protected endpoints use bearer authentication.

### Phase 3 implementation

BCrypt uses cost 12. Login checks a dummy BCrypt hash for unknown addresses and returns the same credentials error for a wrong password. PostgreSQL arbitrates simultaneous registrations through its case-insensitive email index. JWT verification restricts the signature algorithm to HS256 and requires the access type, a UUID subject, issuance time and expiry.

For cookie operations the service first resolves the token hash to a user ID, locks the user row, then locks and reads the token row. The user lock serializes rotations, reuse and logout even when callers present different generations of a family. A valid rotation writes the successor and revokes and links its predecessor in one commit. On reuse the transaction returns an empty result after revoking the family. The controller sends 401 after that transaction has completed. A daily job removes rows whose expiry or revocation is over seven days old.

Spring Security enforces header-only double-submit validation on the two cookie-authenticated POST routes. The refresh cookie is HttpOnly at /api/auth. The readable CSRF cookie uses /. Both use Secure in production and configured Lax or Strict SameSite. The request filter validates the browser origin against the allowlist. nginx replaces incoming forwarded client-address information at the proxy boundary. Security failures use ProblemDetail, and log events carry a server-generated request ID. The client keeps access tokens in memory, restores on startup and retries a protected request at most once after refresh.

## Storage and concurrency

Users join organizations through organization_members. Organizations own invitations and projects. Projects own tasks and history, tasks own comments, and users own refresh-token families. UUID keys, timestamptz audit times, enum checks and case-insensitive unique indexes protect stored data. Composite foreign keys keep a task in its project's organization and restrict assignees to current members. Removing a membership clears only assigned_to. PostgreSQL 16 supports specifying the affected column. History keeps the task UUID and title snapshot after deletion, with its project and organization still enforced. [PostgreSQL 16 foreign keys](https://www.postgresql.org/docs/16/ddl-constraints.html#DDL-CONSTRAINTS-FK)

A partial unique index caps ownership at one. A deferred membership trigger checks the final owner count at commit. A membership trigger alone cannot observe insertion of an organization with zero membership rows. V1 therefore checks organization insertion and ID changes at commit. Membership changes check both affected organizations when a row moves. Whole-organization deletion can cascade, while truncating memberships with surviving organizations fails. Integration tests exercise each lifecycle on PostgreSQL 16. Ownership-changing operations lock the organization and re-read roles. Transfer demotes and flushes before promoting in the same transaction.

Invitations use a one-time link and a stored hash. Lock the organization, revoke an expired pending invitation and flush before replacement. A partial unique index on organization and normalized email prevents two pending invitations. A live duplicate returns 409. Acceptance validates expiry, revocation, prior use and the signed-in email.

Task editing uses optimistic locking because users can leave forms open between reads and writes. Updates and moves carry the observed version. A stale or racing write gets 409 with STALE_VERSION and the current authorized task. Hibernate compares the observed version before applying edits and includes the loaded version in the SQL UPDATE predicate. Each accepted PATCH or move flushes before building its response, including a no-op edit. A failed flush rolls back before the controller opens a fresh membership-checked read for the conflict payload. Task edits and moves acquire compatible shared organization locks so membership changes cannot race the role check, while separate tasks can be updated concurrently. Membership removal can clear an assignee through a database foreign key. Migration V2 advances the task version for that change as well.

The move persists status and position together. The board chooses a position between visible neighbors and uses the task version captured at pickup. A failed move discards the preview and reloads the board. The editor keeps the local draft until the user accepts the latest values or resubmits the changed fields. Short database locks are reserved for operations such as token rotation and ownership transfer. Board, assignment, due-date and chronological history indexes follow the access paths in Section 6.

### Phase 2 persistence boundary

The V1 migration creates nine domain tables. Flyway records its checksum and Hibernate validates mappings on startup. The backend uses UTC for JDBC connections and maps timestamps to Instant. A task due date is a LocalDate. Scoped repository reads carry the organization ID, join through the task for comments, or require a matching membership for organization lookup. Phase 4 builds request authorization and ownership-transfer services on these persistence constraints.

```text
users ----< organization_members >---- organizations ----< projects ----< tasks ----< comments
  |                                        |                  |
  +----< refresh_tokens                    +----< invitations +----< task_history
```

The database enforces the project/organization pair for both tasks and history. The separate assignee membership foreign key can clear assigned_to without altering organization_id. History references a project and keeps a task snapshot. Creator, inviter, author and actor columns reference users so historical attribution can survive membership removal.

### Phase 4 tenant boundary

For authenticated organization, project, task and comment paths, the security filter resolves an OrgContext request attribute from PostgreSQL. For ID-only resources the query joins the stored owner organization to the caller's membership. The service independently checks membership. Member and invitation targets are loaded by both organization and target ID. Unknown fields in management request bodies are rejected. Role decisions have no Redis dependency. The client may keep a view in memory for display, while PostgreSQL remains authoritative for each operation.

Membership mutations take a PostgreSQL row lock on the organization, then read the current caller and target memberships. On transfer, the former OWNER is demoted and that write is flushed before the target is promoted. A waiting transfer rechecks the original caller's role after acquiring the lock. Deletes cascade through the existing database relationships, including clearing the former member's task assignments.

Creating, accepting and revoking invitations use the same organization lock. Acceptance locates that lock by a SHA-256 digest, re-reads the invitation within its organization, checks the signed-in email, expiry and lifecycle state, then creates the membership and marks the invite accepted in one transaction. The UI displays the raw link once. nginx access logs omit query strings and referrers. Only OWNER and ADMIN can list pending invitations.

### Phase 5 projects and tasks

Every project belongs to one organization and inherits its membership. ID-only operations resolve the stored organization through a caller-membership query and load the entity by ID and organization. Writes acquire the organization's existing row lock before rechecking the caller's current role. Assignment validates the selected user against membership in that same organization. Task edit and delete permissions depend on both role and the persisted creator/assignee.

The project name index resolves competing creates and renames. A conflict rolls back the transaction and maps to PROJECT_NAME_EXISTS. Project deletion uses the V1 database cascades. Task lists constrain both project and organization before applying search, filters, the sort whitelist and pagination. Board reads use one repeatable-read transaction so the four bounded column queries see the same snapshot. New tasks, and tasks whose status changes, append to the selected column.

## REST and events

The JSON API groups auth, organizations, members, invitations, projects, tasks, comments, history, activity and dashboard resources under /api. Creation returns 201 with Location and deletion returns 204. Lists whitelist sort fields, cap page size at 100 and return page metadata. The board groups tasks by status in position order with a documented per-column limit. ProblemDetail carries a stable code and field errors where relevant. Public health exposes minimal status. OpenAPI and Swagger UI are available in dev.

SockJS connects through the same-origin `/ws` proxy. STOMP CONNECT validates the signed access token in the native Authorization header and binds the user ID and expiry to the session. Each project SUBSCRIBE resolves the project and the user's current organization membership in PostgreSQL. The only other allowed destination is the caller's own `/user/queue/notifications`. A forbidden subscription or client SEND closes the transport. The delivery thread checks membership and expiry again before handing a project message to the socket. A one-second sweep closes expired sessions. Committed membership removals, role changes, ownership transfers and organization deletions close affected project sessions.

Task creation, edits, moves, deletion and new comments capture immutable event data in the mutation transaction. An after-commit listener sends it to `/topic/projects/{projectId}`. Membership-triggered unassignment emits the task's new version. A deletion carries a versioned tombstone. A comment has its own event ID and retains the task version. Rolled-back transactions produce no broadcast.

The board waits for the subscription receipt before fetching its authoritative snapshot. It merges newer task versions into the query cache, refreshes related data and highlights teammates' changes. Reconnection uses exponential backoff and a fresh access token. The broker runs in one backend process. Offline clients recover by refetching REST data. Multiple backend replicas would require a shared broker relay or fan-out mechanism.

## Redis and verification

Dashboard reads use one PostgreSQL repeatable-read transaction. The route filter and service check current organization membership. The service then reads the organization's dashboard revision and queries the caller's assignments. Spring's RedisCacheManager stores only status counts, priority counts and overdue counts as typed JSON at `dashboard:{orgId}` with a 30-second TTL. The cached envelope includes the organization ID and revision. A cold read calculates all three aggregates in one grouped query. A warm read skips that query.

V3 adds one revision row per changed organization. Task and project writes increment it in the domain transaction and publish an eviction event handled after commit. A rollback preserves the previous revision and entry. Membership removal also invalidates the dashboard because PostgreSQL can clear task assignments. The organization foreign key cleans up revisions on deletion. If a cache fill finishes late or Redis misses an eviction during an outage, the next reader detects the revision mismatch and replaces the entry. A CacheErrorHandler logs failed cache operations and lets the request use PostgreSQL. Redis command and connection timeouts are 500 ms.

Authentication and invitation-accept routes share fixed-window counters under `rate:{scope}:{SHA-256(subject)}`. IP and email have separate scopes for each operation. A Lua script increments the counter and sets its 60-second expiry atomically. Each process keeps at most 20,000 local counters for fallback. A Redis failure switches that subject to the locally observed budget, and a full fallback map denies new subjects during an outage. On reconnect the script carries the local budget forward while preserving the Redis expiry. Outage budgets are per process. Redis contains neither refresh tokens nor membership or role decisions.

The integration suite measures cache hits and misses, inspects JSON and TTLs, and exercises real PostgreSQL and Redis processes.

## Comments and audit history

The collaboration service resolves each task, comment or project through PostgreSQL membership before reading its scoped rows. Comment writes recheck membership under the organization lock. Comment deletion uses the stored author for the MEMBER permission check. Requests supply only comment content. The server supplies the actor, organization, project, task and timestamps.

The task or comment service writes history in the domain transaction. The audit service requires an existing transaction. Creation, deletion and comment addition each write an event. A PATCH records a separate row for each changed status, priority, assignee and due date. Title and description edits store before/after JSON under TASK_UPDATED. An accepted no-op PATCH also records TASK_UPDATED. A board move records both status and position before and after. Removing a membership records each affected unassignment under the acting user before the foreign key clears the assignee. A stale edit, validation failure or transaction rollback produces no committed event.

Each entry keeps the task UUID and title snapshot. The actor foreign key resolves the actor's current display name. COMMENT_ADDED stores the comment UUID so deleting a comment removes its text while preserving attribution. V1 defines nine audit actions and the project-level cascade. Existing task history becomes visible through the feeds, and the application records new actions from this phase forward. No historical events are inferred for earlier unaudited changes.

Task and project timelines use creation time and a UUID tie-breaker. Task history is available while the task exists. After deletion its history is accessible through the authorized project feed and, while recent, the organization dashboard. The dashboard queries the latest ten entries from PostgreSQL in the same read transaction as the membership check. Comments and activity stay outside the Redis statistics cache.

## Responsive workspace

The protected workspace loads as a separate JavaScript chunk after session restoration. Desktop routes share a sidebar and top bar. At 760 CSS pixels and below, a native modal drawer exposes the same navigation. The active route is announced through the current link. Escape restores focus to the opener, while route changes move focus to the main content. The account disclosure keeps logout available on every workspace route.

Tailwind theme tokens define the neutral palette, green accent, borders and panel radius. Shared form and dialog components preserve native constraint validation and modal keyboard behavior. Field errors are associated with the invalid control and preserve existing help text. Mutation feedback uses dismissible live messages. The rendering error boundary provides a recovery link. Loading indicators respect reduced-motion preferences.

Board columns wrap from four to two to one. Task cards pair text with priority, assignment and due-date indicators. The notification bell renders in the top bar while its state and subscription remain scoped to the authorized, mounted board. Moving between viewports changes presentation without reconnecting the project or changing permissions.

## Container runtime and CI

Compose runs the database and cache under their image-provided service accounts, Java under UID 10001 and nginx under its nginx account. All four drop Linux capabilities and use no-new-privileges. PostgreSQL keeps its data on the named volume. nginx listens on container port 8080, mapped to loopback port 3000 on the host. At startup, nginx renders only the BACKEND_URL environment variable into its proxy template under /tmp/nginx-conf. Its PID file is under /tmp. The bundled static site, template and global nginx configuration are root-owned.

PostgreSQL readiness and Redis PING gate backend startup. The backend image probes aggregate Actuator health before Compose starts nginx. The frontend image separately probes the static index. A healthy frontend indicates that nginx serves the SPA. The proxied /api/health endpoint reports backend and dependency health.

The push and pull-request workflow uses separate Ubuntu jobs for Maven verification, frontend verification on current Node LTS, Chromium end-to-end tests against Compose, and independent application image builds. Each browser job generates its own temporary database and JWT secrets. Only failed runs upload the Playwright HTML report, with seven-day retention. The workflow has read-only repository permissions.

## Deployment boundaries and design trade-offs

Local Compose sends browser API and SockJS requests through nginx. In the production guide, Caddy terminates HTTPS, routes API and SockJS traffic directly to Spring and sends static requests to nginx. Its health route maps to the Spring health endpoint. The distinction matters because Spring uses the forwarded scheme and client address for cookies and rate limiting. The generated OpenAPI JSON is available at GET /v3/api-docs on the local development backend. The production security chain denies access to that route.

Refresh-token hashes and family links live in PostgreSQL so rotation, reuse detection and family revocation survive Redis restarts and commit atomically. Redis handles expiring counters and rebuildable aggregates. Task edits use optimistic versions because a database lock cannot be held while someone fills in a browser form. The short transaction that changes ownership or rotates a refresh token can serialize competing requests at the database. The embedded STOMP broker avoids a separate messaging service for a single backend. Multiple replicas would need coordinated subscriptions, delivery and session invalidation.
