# CollabBoard

CollabBoard gives teams a shared Kanban board while keeping each organization's projects, members and activity private. Two people can edit the same task, see which change was saved, and resolve the conflict without losing the first edit. The board shows committed changes to connected teammates.

![Planning board with four task columns and a completed task](docs/screenshots/desktop-board.png)

The same collaboration session is shown in the [phone view](docs/screenshots/phone-board.png) and [tablet view](docs/screenshots/tablet-board.png). Playwright captured the running application using fixture accounts.

## How a task edit reaches another browser

```mermaid
flowchart LR
    A[React client] -->|PATCH with JWT and task version| P[Same-origin proxy]
    P --> S[Spring Boot]
    S -->|Check membership, write task and history| DB[(PostgreSQL)]
    S -->|After commit, invalidate statistics| R[(Redis)]
    S -->|After commit, publish STOMP event| B[Subscribed client]
    B -->|Refetch board| P
```

Spring Boot and Java 21 keep authorization, task writes and audit records in one transaction. PostgreSQL enforces relationships and supplies durable state. Flyway versions those constraints. Redis shares short-lived rate limits and dashboard statistics. SockJS and STOMP carry project notifications. React with strict TypeScript and TanStack Query manages server data, form state and refetches. Docker Compose runs the same four services for local review and browser tests.

The local development backend generates an [OpenAPI JSON reference](http://localhost:8080/v3/api-docs) from its REST controllers. Start the stack below before opening it. The examples in this README describe the required authentication, cookies, role checks and conflict handling.

## Run with Docker Desktop

Use PowerShell from the repository root with Docker Desktop running in Linux container mode. On first setup, create the local configuration and generate independent database and JWT secrets. Keep this file for subsequent starts because PostgreSQL initializes the volume with its original password.

```powershell
if (Test-Path .env) { throw 'An .env already exists. Use it to start the stack.' }
Copy-Item .env.example .env
$configText = Get-Content -Raw .env
foreach ($setting in 'POSTGRES_PASSWORD','JWT_SECRET') {
    $bytes = New-Object byte[] 48
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes)
    $rng.Dispose()
    $configText = $configText.Replace("$setting=", "$setting=" + [Convert]::ToBase64String($bytes))
}
Set-Content -LiteralPath .env -Value $configText -Encoding ascii
```

```powershell
docker compose up --build -d --wait
docker compose ps
Invoke-RestMethod http://localhost:8080/actuator/health
```

Open [CollabBoard on localhost](http://localhost:3000). The public health response includes the combined status of the backend, PostgreSQL 16 and Redis 7. To stop the stack and preserve the database volume, run `docker compose down`.

## Manual deployment

Follow the [deployment guide](docs/deployment.md) to set up a single-VM HTTPS installation, configure production secrets and cookies, and verify the live application. The guide also covers managed data services and separate-origin hosting constraints.

## Run the development servers

Install JDK 21 and Node.js 24 LTS with npm. Use the same root .env as above. From the repository root, stop any full stack already using the local ports and start the data services.

```powershell
docker compose down
docker compose up -d --wait postgres redis
```

In one PowerShell window, start the backend. The default dev profile imports the root .env when launched from backend/.

```powershell
Set-Location backend
./mvnw.cmd spring-boot:run
```

In another window, run the following from the repository root and open [the Vite development server](http://localhost:5173).

```powershell
npm --prefix frontend ci
npm --prefix frontend run dev
```

Vite proxies /api and /ws in development. In Compose, nginx serves the built SPA and proxies those paths using BACKEND_URL at container startup. Both proxies expose the public Actuator health check at /api/health. The current frontend reads that endpoint when the page loads.

## Accounts and sessions

Open /register to create an account or /login to sign in. Registration accepts a name, email and password. Passwords require at least eight characters and at most 72 UTF-8 bytes for BCrypt. The browser keeps the access JWT in memory and restores the session through an HttpOnly refresh cookie on reload.

| Method and path | Result |
| --- | --- |
| POST /api/auth/register | 201 with Location /api/me, user, access token and session cookies |
| POST /api/auth/login | 200 with the same session payload |
| GET /api/me | 200 with the account ID, name and email for the bearer token |
| POST /api/auth/refresh | 200 with a replacement refresh cookie, access token and user |
| POST /api/auth/logout | 204, revokes the refresh family and expires both cookies |

Refresh and logout require the X-XSRF-TOKEN header matching the readable XSRF-TOKEN cookie. The backend checks Origin, or Referer when Origin is absent. Set CORS_ALLOWED_ORIGINS to exact public origins. For production use HTTPS, a randomly generated Base64 JWT_SECRET of at least 32 decoded bytes and COOKIE_SECURE=true. The default access lifetime is 15 minutes and the refresh lifetime is seven days.

Reusing a rotated token revokes its entire family. Simultaneous refreshes in different tabs can require a new login. Axios shares one in-flight refresh within a tab. Logout ends refresh capability and clears client state. An already-issued access JWT expires at its signed deadline.

Redis limits registration, login, refresh and invitation acceptance to ten attempts per 60-second window per IP and per account email when available. Backend instances share the counters. The eleventh attempt receives HTTP 429 and a Retry-After header. During a Redis outage each instance enforces a bounded local budget. An outage across several instances therefore loses the single shared limit until Redis returns. The local Compose backend port is loopback-only. Keep backend access behind a trusted proxy when deploying, since the server consumes forwarded headers.

## Organizations and invitations

Create an organization from the workspace sidebar. Its creator becomes the OWNER in the same transaction. The switcher lists your memberships. Settings shows the current roster and the actions available to your role.

| Role | Organization settings |
| --- | --- |
| OWNER | Rename or delete the organization, transfer ownership, change roles, remove members, invite ADMINs or MEMBERs, and revoke pending invitations. Transfer ownership before leaving. |
| ADMIN | Invite and remove MEMBERs, revoke pending invitations, or leave. |
| MEMBER | View the organization and members, or leave. |

Inviting generates a copyable link valid for seven days. The raw token appears only at creation. A new user can follow the link, register with the invited email and return to the invitation to accept. A valid pending invite blocks a duplicate. After expiry, creating a replacement revokes the expired row. Every organization must still have exactly one owner after a transfer.

The organization and member endpoints live under /api/organizations. Role changes, including transfer, use PATCH /api/organizations/{orgId}/members/{memberId}. Invitation creation, listing and revocation are under /api/organizations/{orgId}/invitations. POST /api/invitations/accept takes the token and the signed-in identity. A foreign or missing resource returns 404. A member who lacks permission for an action in their organization receives 403.

To run the full browser suite, point E2E_BASE_URL at a disposable running stack. The two Playwright workflows cover registration through drag-and-drop persistence, foreign project URLs, invitation acceptance, and live delivery between two signed-in users. They create fixture accounts and organizations. This PowerShell example uses installed Microsoft Edge.

```powershell
$env:E2E_BASE_URL = 'http://localhost:3000'
$env:PLAYWRIGHT_CHANNEL = 'msedge'
npm --prefix frontend run e2e
```

## Projects, tasks and boards

Open an organization's overview or choose **Projects** in its sidebar. OWNERs and ADMINs can create, rename and delete projects. Every organization member can view projects and create tasks. A MEMBER can edit tasks they created or are assigned to, and delete tasks they created. Use the task editor to change status or assignment. The board displays up to 50 tasks per column, with the full column count. **Search and filter tasks** opens the paginated list.

| Resource | Operations |
| --- | --- |
| /api/organizations/{orgId}/projects | GET a page or POST a project |
| /api/projects/{projectId} | GET, PATCH or DELETE a project |
| /api/projects/{projectId}/tasks | GET a filtered page or POST a task |
| /api/tasks/{taskId} | GET, PATCH or DELETE a task |
| /api/tasks/{taskId}/move | POST status, numeric position and the observed task version |
| /api/projects/{projectId}/board | GET four status columns in position order |

Project names must be nonblank and at most 100 characters. Names are case-insensitively unique within the organization. A duplicate returns 409 with PROJECT_NAME_EXISTS. Partial updates preserve omitted fields. A description, due date or assignee can be cleared with JSON null. The project and organization of an existing task are immutable in this API. Project deletion also deletes the project's tasks, comments and history.

Both list endpoints accept page (zero-based), size (1–100, default 20) and sort (default createdAt,desc). Results include content, page, size, totalElements and totalPages. Project sort fields are name, createdAt and updatedAt. Task sort fields are title, status, priority, dueDate, createdAt, updatedAt and position. Each sort accepts asc or desc and uses the UUID to break ties. Task filters are status, priority, assigneeId and q (case-insensitive literal title search).

### Concurrent edits and board moves

Task reads include a numeric `version`. Send that version with every task PATCH or move. A successful write returns the updated task and increments its version. A stale write returns HTTP 409 with `code: "STALE_VERSION"` and the authorized task in `currentTask`. A missing or invalid version returns 400.

The editor shows your draft alongside the server values. **Use theirs** fetches the latest task into the form. **Keep mine** retries only the fields you changed against the displayed server version. A further change prompts for another decision.

Drag a card by its **Move** handle, or focus the handle, press Space, use the arrow keys and press Space to drop. Escape cancels. The board previews a drop immediately and reloads after the request. A stale drop restores the server order and explains the conflict. The browser suite exercises these moves on a disposable Compose stack.

## Comments and activity

Open **Discussion** on any task card to read the thread, post a comment and view task history. The same thread and history appear in the task editor. All organization members may comment. OWNER and ADMIN can delete any comment in their organization. MEMBER can delete their own comments. Comments must contain nonblank text of at most 5,000 characters.

| Endpoint | Behavior |
| --- | --- |
| GET or POST /api/tasks/{taskId}/comments | Read comments oldest first, or create one with a JSON content string. Creation returns 201 and a Location header. |
| DELETE /api/comments/{commentId} | Delete a permitted comment and return 204. |
| GET /api/tasks/{taskId}/history | Read the existing task's timeline, newest first. |
| GET /api/projects/{projectId}/activity | Read the project timeline, including deleted tasks. Accepts page, size and sort by createdAt. Defaults to 20 entries, newest first. |

**Show project activity** opens the paginated project timeline. The organization dashboard shows its ten latest events. Each event identifies the actor and preserves the task title at the time of the change. Task deletion removes its comments and retains its history in the project feed. Deleting the project removes that project's history.

## Organization dashboard

The organization overview calls `GET /api/organizations/{orgId}/dashboard`. It shows task counts by status and priority, overdue work, your assignments and recent activity. Overdue means due before the database's current date and still open. The shared statistics expire in 30 seconds and a committed project or task change evicts them immediately. Personal tasks and membership checks come from PostgreSQL on each request.

When Redis is unavailable, a member can still load the dashboard and change tasks. PostgreSQL tracks a revision per organization so a failed eviction or delayed cache fill cannot restore an outdated result after Redis recovers. The combined health endpoint reflects the Redis outage.

## PostgreSQL schema

```mermaid
erDiagram
    USERS ||--o{ ORGANIZATION_MEMBERS : joins
    ORGANIZATIONS ||--|{ ORGANIZATION_MEMBERS : includes
    USERS ||--o{ REFRESH_TOKENS : authenticates
    ORGANIZATIONS ||--o{ INVITATIONS : issues
    ORGANIZATIONS ||--o{ PROJECTS : owns
    PROJECTS ||--o{ TASKS : contains
    ORGANIZATION_MEMBERS o|--o{ TASKS : assigned
    TASKS ||--o{ COMMENTS : receives
    PROJECTS ||--o{ TASK_HISTORY : retains
    ORGANIZATIONS ||--o| DASHBOARD_REVISIONS : versions
```

Flyway applies the versioned SQL in [db/migration](backend/src/main/resources/db/migration) at startup. Hibernate validates the entity mappings against the migrated database. Add a new numbered migration for subsequent changes so previously applied checksums remain valid.

Each organization must have exactly one OWNER when a transaction commits. Create the organization and its first OWNER together. Transfers demote the old owner before promoting the new one in the same transaction. PostgreSQL also enforces project and assignee tenant boundaries. Removing a membership clears only that assignee from tasks in that organization. Task history retains the task UUID and title after a task is deleted.

## Verify the build and database

```powershell
Push-Location backend
./mvnw.cmd -B verify
Pop-Location
npm --prefix frontend ci
npm --prefix frontend test
npm --prefix frontend run build
```

Run Maven verify with Docker Desktop available. Maven Failsafe starts disposable PostgreSQL 16 and Redis 7 containers, runs the real Flyway migration and validates the JPA mappings. Tests exercise ownership at commit, required columns, relational constraints, scoped lookups and the public liveness response. The image build runs Maven package. Full integration verification runs on the host where Testcontainers can reach Docker. The full Compose check above exercises the database and Redis health contributors. The frontend build type-checks the source and creates the production assets. See [progress](docs/PROGRESS.md) for measured results and [architecture](docs/architecture.md) for the planned application design.

## Live project boards

Open the same project as two organization members. Once both boards display **Board synced**, moving a task in either window updates the other board. The receiving board highlights the task and adds a notification with the teammate's name. Opening **Notifications** displays recent changes.

The browser connects to SockJS at `/ws` and authenticates its STOMP session with the in-memory access token. PostgreSQL membership checks protect project subscriptions and delivery. Task and comment events are sent after their database transaction commits. If the connection drops, the board reconnects and fetches current data. The in-memory broker supports a single backend instance.

## Using the workspace

The sidebar contains the organization switcher, Overview, Projects and Settings. On a phone, open **Menu** to reach the same controls. Escape closes the drawer and returns focus to Menu. **Account** in the top bar includes sign out. On a project board, the notification bell opens that board’s recent teammate updates.

The board uses four columns on wide screens, two at intermediate widths and one on phones. Use the Move handle with a pointer, or focus it and press Space, an arrow key and Space to drop. The task editor also provides a Status selector. Cards label overdue dates in text. The Overview page shows status, priority, overdue and assignment counts, with recent activity underneath.

Run `npm --prefix frontend run lint`, `npm --prefix frontend test` and `npm --prefix frontend run build` for frontend checks. The Playwright suite exercises desktop, phone and tablet viewports and saves board screenshots to its local test-results directory.

## Continuous integration and container checks

The [CI workflow](.github/workflows/ci.yml) runs on pushes and pull requests. It checks the Java 21 backend with Maven and Testcontainers, runs frontend lint, tests and the production build on current Node LTS, runs Chromium against a fresh Compose stack, and builds both runtime images independently. A failed browser run uploads its HTML report as `playwright-report`. CI status for this phase is recorded in [the progress log](docs/PROGRESS.md).

To repeat the clean-start check locally, first free the documented loopback ports and configure the root .env using the setup instructions above. Use a dedicated Compose project name for this check. The down command deletes that project's database volume.

```powershell
docker compose -p collabboard-cold-check down -v
docker compose -p collabboard-cold-check up --build -d --wait --wait-timeout 180
docker compose -p collabboard-cold-check ps
Invoke-RestMethod http://localhost:3000/api/health
```

To run the CI browser checks against this stack using the bundled Chromium browser, open PowerShell in the frontend directory.

```powershell
npm ci
npx playwright install chromium
$env:PLAYWRIGHT_HTML_OPEN = 'never'
$env:E2E_BASE_URL = 'http://localhost:3000'
Remove-Item Env:PLAYWRIGHT_CHANNEL -ErrorAction SilentlyContinue
npm run e2e -- '--reporter=line,html'
```

Return to the repository root and run `docker compose -p collabboard-cold-check down -v` to remove the disposable stack and its fixtures.

## Known limitations

The in-memory STOMP broker serves one backend instance. Disconnected clients need to reload current state and cannot replay missed notifications. The board displays the first 50 tasks per column and links to the paginated task list for the remainder. Invitation delivery relies on sharing the generated link. Independent browser tabs racing to rotate the same refresh token can trigger a fresh login.

## Lessons learned and future improvements

- A unique partial index prevents two owners, but an organization with no members also satisfies that index. A deferred constraint checks for an owner at commit, including when the organization is first inserted.
- Deleting an assignee's membership changes a task outside the ordinary task editor. Incrementing the task version in the database makes a stale editor see that change.
- A browser conflict test became reproducible when it controlled the order of the two actual writes and asserted the server's 409 response.
- For a larger deployment, evaluate a shared message broker and exercise backup restoration on the target infrastructure. A cross-browser and assistive-technology review would extend the current Chromium and keyboard checks.
