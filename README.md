# CollabBoard

CollabBoard is a multi-tenant project collaboration application in development. Phase 1 provides the Java 21 / Spring Boot backend, a React / TypeScript / Tailwind landing page and a local four-service stack. The page displays the backend's current health on load. Accounts, boards and tenant data are scheduled for later phases.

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

## Verify the scaffold

```powershell
Push-Location backend
./mvnw.cmd -B verify
Pop-Location
npm --prefix frontend ci
npm --prefix frontend run build
```

The backend test checks the public liveness response with the test profile. The full Compose check above exercises the database and Redis health contributors. The frontend build type-checks the source and creates the production assets. See [progress](docs/PROGRESS.md) for measured results and [architecture](docs/architecture.md) for the planned application design.
