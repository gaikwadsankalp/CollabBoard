# Manual deployment

Use one small Linux VM, one public hostname and the existing Compose stack. Caddy on the host terminates HTTPS. It forwards REST and WebSocket traffic directly to Spring and sends page requests to nginx. PostgreSQL 16 and Redis 7 stay on the VM. This keeps the bill to one VM plus any domain, backups and storage you select. A shared-CPU DigitalOcean Basic Droplet is one option. Check its current monthly price and allow memory and disk for a Maven build, a Node build, the running services and PostgreSQL growth. There is no measured minimum VM size for CollabBoard. [Droplet pricing](https://www.digitalocean.com/pricing/droplets)

## 1. Prepare the host and DNS

1. Provision an Ubuntu VM with persistent storage. Install Docker Engine, the Compose plugin and Caddy as a host service. Give your operator account access to Docker and to the commands that install and reload Caddy. [Docker Engine on Ubuntu](https://docs.docker.com/engine/install/ubuntu/) · [Caddy installation](https://caddyserver.com/docs/install)
2. Point a real DNS A record at the VM. Publish an AAAA record only if IPv6 reaches the same ingress. Allow inbound TCP 80 and 443 for Caddy and restrict SSH to your administration source. Keep ports 3000, 8080, 5432 and 6379 on loopback as defined in Compose. Keep Caddy directly internet-facing for the client-IP configuration below.
3. Use one backend instance. The in-memory STOMP broker delivers project events to clients connected to that instance. Keep the Compose project name stable so later releases find the same PostgreSQL volume.

## 2. Stage a release and configuration

From **Windows PowerShell in the repository root**, select the reviewed commit. The following first-install commands use OpenSSH and a private staging directory on your workstation. Use your own hostname and SSH target. Run each block only after the preceding commands succeed.

```powershell
$PublicHost = (Read-Host 'Public DNS hostname, without scheme, port or path').Trim()
if ([Uri]::CheckHostName($PublicHost) -ne [UriHostNameType]::Dns) { throw 'A DNS hostname is required' }
$Target = Read-Host 'SSH target (user@host)'
$Stage = Join-Path ([IO.Path]::GetTempPath()) ('collabboard-release-' + [Guid]::NewGuid())
New-Item -ItemType Directory -Path $Stage | Out-Null
git rev-parse HEAD
git archive --format=tar.gz --output="$Stage/release.tar.gz" HEAD
```

Generate the two secrets once for a **new production database**. Store the resulting configuration in an access-controlled secret store. For an update, reuse the production configuration. Changing the PostgreSQL environment password alone does not change the role password in an existing volume.

```powershell
$config = (Get-Content -Raw .env.example).Replace('SPRING_PROFILES_ACTIVE=dev', 'SPRING_PROFILES_ACTIVE=prod').Replace('COOKIE_SECURE=false', 'COOKIE_SECURE=true').Replace('http://localhost:3000,http://localhost:5173', "https://$PublicHost")
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
try {
    foreach ($name in 'POSTGRES_PASSWORD','JWT_SECRET') {
        $bytes = New-Object byte[] 48
        $rng.GetBytes($bytes)
        $config = $config.Replace("$name=", "$name=" + [Convert]::ToBase64String($bytes))
    }
} finally { $rng.Dispose() }
Set-Content -LiteralPath "$Stage/.env" -Value $config -Encoding ascii
```

| Setting | Value or purpose |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `prod` enables the production configuration and its secure-cookie startup check. |
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | Database name, login and independent generated password. The backend runs Flyway migrations and Hibernate schema validation on startup. |
| `POSTGRES_HOST` | Compose supplies `postgres` to the backend. The default JDBC port is 5432. |
| `REDIS_HOST`, `REDIS_PORT` | Compose supplies `redis` and `6379` to the backend, overriding local-development values in the env file. |
| `JWT_SECRET` | Base64-encoded random signing key, at least 32 decoded bytes. Keep it across restarts. Replacing it invalidates outstanding access tokens. |
| `JWT_ACCESS_TTL_MINUTES`, `REFRESH_TTL_DAYS` | Positive lifetimes. The template sets 15 minutes and 7 days. |
| `COOKIE_SECURE`, `COOKIE_SAMESITE` | `true` and `Lax` for this HTTPS deployment. `Strict` is also accepted. |
| `CORS_ALLOWED_ORIGINS` | Exact public browser origin, including `https://` and any non-default port. Use no trailing slash, path or wildcard. This list also governs STOMP origins and the Origin/Referer check on refresh and logout. |
| `BACKEND_URL` | nginx runtime upstream, `http://backend:8080` on the Compose network. Frontend code calls relative `/api` and `/ws` paths. |

## 3. Route HTTPS and start the services

Save the following as `Caddyfile` inside `$Stage`, replacing `PUBLIC_HOST_NAME` with the DNS hostname from step 2. The two upstream addresses are the loopback ports on the **VM host**. Caddy sets the forwarded scheme, host and client address for Spring and supports WebSocket upgrades. Removing competing forwarded headers keeps clients from supplying alternate proxy metadata. Direct API routing also preserves the public HTTPS scheme and per-client IP limits that would otherwise see the intervening nginx hop. Leave Caddy access logging disabled or redact invitation query strings before enabling it. [Caddy reverse proxy](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy) · [Automatic HTTPS requirements](https://caddyserver.com/docs/automatic-https/)

```caddyfile
(spring) {
	reverse_proxy 127.0.0.1:8080 {
		header_up -Forwarded
		header_up -X-Forwarded-Port
		header_up -X-Forwarded-Prefix
		header_up -X-Forwarded-Ssl
	}
}

PUBLIC_HOST_NAME {
	handle /api/health {
		rewrite * /actuator/health
		import spring
	}
	@application path /api /api/* /ws /ws/*
	handle @application {
		import spring
	}
	handle {
		reverse_proxy 127.0.0.1:3000
	}
}
```

Create a new private release directory for the first installation. The first command fails if the directory already exists. **Stop on that failure** to preserve existing credentials.

```powershell
ssh $Target 'mkdir -m 700 collabboard-release'
if ($LASTEXITCODE -ne 0) { throw 'Use the update procedure for an existing installation' }
scp "$Stage/release.tar.gz" "$Stage/.env" "$Stage/Caddyfile" "${Target}:collabboard-release/"
if ($LASTEXITCODE -ne 0) { throw 'Release upload failed' }
ssh $Target 'chmod 600 collabboard-release/.env && tar -xzf collabboard-release/release.tar.gz -C collabboard-release'
ssh $Target 'cd collabboard-release && docker compose -p collabboard-prod up --build -d --wait --wait-timeout 180'
ssh $Target 'cd collabboard-release && docker compose -p collabboard-prod ps'
```

Validate the *staged* proxy file, then install it on this dedicated VM. If Caddy also serves other sites, add this site to the existing configuration and validate the whole configuration before reloading. Keep Caddy's certificate storage persistent. Confirm the public hostname is present in the certificate.

```powershell
ssh -t $Target 'sudo caddy validate --adapter caddyfile --config collabboard-release/Caddyfile'
if ($LASTEXITCODE -ne 0) { throw 'Caddy configuration failed validation' }
ssh -t $Target 'sudo install -m 644 collabboard-release/Caddyfile /etc/caddy/Caddyfile && sudo systemctl reload caddy'
```

After the secret-store copy and installation are confirmed, remove the temporary workstation copy of the credentials with `Remove-Item -LiteralPath "$Stage/.env"`. Keep the production env file outside Git.

## Hosting variations

**Same site and same origin are different.** Two HTTPS subdomains may be same-site while having different origins. With the configuration above the browser sees exactly one origin. The refresh cookie is host-only, Secure, HttpOnly and scoped to `/api/auth`. The host-only `XSRF-TOKEN` cookie is readable at `/` so Axios can send `X-XSRF-TOKEN`. Access tokens remain in memory. Physical separation of frontend and backend is compatible with this arrangement if the public gateway still routes both paths under the frontend origin.

**A browser calling a different site directly** would normally require `SameSite=None; Secure`, credentialed CORS for the exact frontend origin and a way for the frontend to obtain its CSRF token. Browsers can also block third-party cookies. This release accepts only `Lax` or `Strict` and reads its CSRF cookie on the page origin. Setting CORS alone cannot make a separate API hostname work. For a static host, supply a same-origin reverse proxy for REST, the health rewrite and the full SockJS/WebSocket path including upgrades; use the nginx/VM layout if the host only supports static rewrites.

**Managed data services are optional.** The VM recipe uses the included PostgreSQL and Redis services. When provisioning application containers independently, inject the backend variables in the host's secret manager. For managed PostgreSQL 16, set `SPRING_DATASOURCE_URL` to the provider's JDBC URL, `POSTGRES_USER`, `POSTGRES_PASSWORD` and a role that can apply the migrations in the target schema. Use `sslmode=verify-full` and the provider's trusted root certificate as appropriate. For a Redis-compatible **TCP** endpoint set `REDIS_HOST`, `REDIS_PORT` and the required `SPRING_DATA_REDIS_USERNAME`, `SPRING_DATA_REDIS_PASSWORD` and `SPRING_DATA_REDIS_SSL_ENABLED=true` for TLS. Provide the provider CA if it is outside the runtime trust store. The service must support the app's GET/SET, expiration, deletion and Lua rate-limit operations. The stock Compose file fixes the internal hostnames and dependency checks; simply changing its env file does not switch it to managed services. Allow only the backend to reach those endpoints. [pgJDBC TLS](https://jdbc.postgresql.org/documentation/ssl/) · [Spring Boot connection properties](https://docs.spring.io/spring-boot/3.5/appendix/application-properties/index.html)

## Post-deploy smoke tests

Use the real hostname and dedicated test accounts. The PowerShell checks below use normal certificate validation.

```powershell
$Origin = "https://$PublicHost"
(Invoke-RestMethod "$Origin/api/health").status
(Invoke-WebRequest "$Origin/register" -UseBasicParsing).StatusCode
(Invoke-RestMethod "$Origin/ws/info").websocket
```

- [ ] HTTP redirects to HTTPS, the certificate validates, health returns `UP`, the SPA route returns `200`, and SockJS advertises WebSocket support. In the browser, confirm the STOMP board reaches **Board synced**.
- [ ] Register or sign in. Inspect cookie **attributes** without copying values. Reload and confirm session restoration. A refresh without the CSRF header or with a foreign Origin must return `403`. Logout clears the session and reload returns to sign-in.
- [ ] Create an organization, project and task. Invite a second account and accept in a separate browser context. Move the task in the first window and confirm the named card and notification appear in the second without reloading. Reload to verify persistence and check task history.
- [ ] Open the project URL as a third, unrelated account. Expect the not-found view and no project data.
- [ ] Check the backend startup logs for successful Flyway migration and schema validation. Check proxy and backend logs for errors without sharing credentials or invitation URLs.

The stock Compose services have no automatic restart policy. After a VM reboot, start Docker and repeat the Compose up command in the release directory, then verify public health. This single-host setup has no failover.

For later releases, back up PostgreSQL off-host and verify restore before applying migrations. Retain the previous application revision, secrets and Caddy configuration. Stage the new source in a fresh directory with the same protected env file, then use the same Compose project name. If startup fails, inspect service health and migration logs. An older image can be restarted only with a compatible schema; otherwise restore the pre-release database backup together with the matching application revision. Reserve volume deletion for disposable test stacks.

**Deployment status.** The same-origin production profile was rehearsed locally. Provisioning a public host, paying for resources, configuring DNS, issuing a publicly trusted certificate and completing the smoke tests on that host are operator steps. No live deployment URL has been established.
