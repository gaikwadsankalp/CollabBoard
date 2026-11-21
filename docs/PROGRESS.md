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
