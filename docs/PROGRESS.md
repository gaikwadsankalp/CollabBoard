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
