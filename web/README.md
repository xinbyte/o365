# O365 Admin Web

React + TypeScript + Vite front-end for the O365 admin console. It implements the 2026 design language from `docs/ui-ux-redesign-2026.md` and can run in two modes:

- **Mock mode** (default for `npm run dev`): local demo data, no backend required.
- **Backend mode**: Spring Boot `/api/v1` BFF, session login, DB-backed tenants and users.

## Run (mock)

```bash
cd web
npm install
npm run dev
```

Open `http://localhost:5173/app/`.

## Run (full stack with Docker)

### Full / real-tenant mode (default)

```bash
docker compose -f deploy/docker-compose.yml up -d --build
```

Open `http://localhost:18081/app/`.

The image is a **single container**: Spring Boot serves the React UI at `/app/`, the API at `/api/v1`, and the legacy pages at `/`. It uses **no `demo` profile** and a separate `o365-real-data` volume. It does not seed demo tenants.

If the database is empty, create the first platform administrator at:

```text
http://localhost:18081/
```

Then log in to `http://localhost:18081/app/` and use `Tenants` → `Add tenant` to add the real tenant. Legacy Office config is not required.

### HTTPS

By default, TLS is terminated by an external reverse proxy. Compose publishes the single container on `18081`; expose `443` at the proxy and keep `18081` on the LAN or restrict it with a firewall.

The backend trusts `X-Forwarded-*` headers (`server.forward-headers-strategy=framework`), so redirects use the original HTTPS scheme. Set `SESSION_COOKIE_SECURE=true` when the public site is HTTPS behind the proxy; native TLS mode enables it automatically. See `docs/https-deployment.md` for Nginx/Caddy examples.

Optional native TLS is available with `TLS_ENABLED=true`:

```bash
docker run --rm \
  -p 18443:8443 \
  -v "$PWD/data:/data" \
  -e TLS_ENABLED=true \
  -e TLS_MODE=self-signed \
  -e TLS_KEY_STORE_PASSWORD='change-this' \
  o365:latest
```

`TLS_MODE=provided` uses a mounted PKCS12 certificate; `TLS_MODE=self-signed` generates and persists one under `/data/tls/`. Both `/app/` and `/api/v1` are served from the same HTTPS port. Full details: `docs/https-deployment.md`.

### Demo mode

```bash
docker compose -f deploy/docker-compose.demo.yml up -d --build
```

The demo Compose file is pinned to the `o365-demo` project (`name: o365-demo`), so it does not collide with the real stack's default `deploy` project.

Open `http://localhost:18082/app/`.

Demo login:

```text
username: admin
password: demo123
```

The demo container runs with `SPRING_PROFILES_ACTIVE=demo` on `http://localhost:18082`, serves `/app/` and `/api/v1`, and seeds five tenants, health metrics, report snapshots, and cached users.

Stop:

```bash
docker compose -f deploy/docker-compose.yml down
# or
docker compose -f deploy/docker-compose.demo.yml down
```

## Real tenant mode vs demo mode

The backend has two explicit modes:

- **Real mode (default, no `demo` profile)**: `/api/v1` calls Microsoft Graph using the tenant's own `tenantId`, `appId`, and `secretId`. It uses a per-tenant token cache and retries Graph throttling.
- **Demo mode (`SPRING_PROFILES_ACTIVE=demo`)**: uses seeded `ta_office_info`, `ta_tenant_metric`, `ta_user_snapshot`, and `ta_app_rpt`. User CRUD writes the snapshot table; no Graph call is made.

The Compose demo runs in demo mode. To test a real tenant:

1. Start the backend **without** `SPRING_PROFILES_ACTIVE=demo` (or set it to an empty value).
2. Register a platform admin at `/` if the database is empty.
3. Open `/app/` → `Tenants` → `Add tenant`; fill name, tenantId, appId, secret, and validate credentials. No legacy config page is required.
4. Grant the application permissions listed in the project README (application permissions, not delegated).
5. Click `Validate` on the tenant detail page (or call `POST /api/v1/tenants/{seqNo}/sync`) to populate `ta_tenant_metric` from Graph.
6. Open `/app/` and use the tenant.

A new tenant is synced automatically after creation. If sync fails, the tenant shows `Not synced` and zero values; it does **not** report `No admin` or `Secret expiring` until real metrics exist.

Admin counts are computed from the Global Administrator role member list and each member's `accountEnabled` flag. This avoids unreliable `$count`/`$filter` behavior on directory role members.

Secret expiry is read from the application's `passwordCredentials` (`endDateTime`), not guessed. If `Application.Read.All` is unavailable or the application has no password credential, the API returns `secretKnown=false` (or `secretEndDate=null`) and the UI shows `Unknown` / `No secret` instead of a fake 365-day expiry.

Required Graph application permissions for the wired operations:

```text
User.ReadWrite.All
Directory.ReadWrite.All
RoleManagement.ReadWrite.Directory
Domain.ReadWrite.All
Reports.Read.All
Application.Read.All          # secret expiry / credentials
Sites.FullControl.All         # SPO health check
```

`User.ManageIdentities.All` is needed by some legacy user flows; `Application.ReadWrite.All` is needed for secret rotation.

## Backend integration status

> Full feature-by-feature status and the P0–P4 execution plan: `docs/frontend-backend-status-2026-11.md`.
>
> P0-P4 are complete. RBAC/platform roles, Step-up, usage reports, report CSVs, applications lifecycle, and Alert center were added on 2026-11-15/16.
>
> The status below describes the real-backend mode (`VITE_USE_MOCK=false`). In mock mode every page uses local demo data.

Implemented:

- Session auth: `GET/POST /api/v1/auth/setup`, `POST /api/v1/auth/login`, `GET /api/v1/auth/me`, `POST /api/v1/auth/logout`, `POST /api/v1/auth/step-up`
- Public invitation redemption: `GET/POST /api/v1/invitations/register`
- `GET /api/v1/tenants`
- `POST /api/v1/tenants` — create and validate a tenant
- `PATCH /api/v1/tenants/{seqNo}` — update metadata/credentials
- `DELETE /api/v1/tenants/{seqNo}` — delete tenant and cached data
- `POST /api/v1/tenants/validate` — validate credentials before saving
- `POST /api/v1/tenants/{seqNo}/validate` — validate stored credentials
- `GET /api/v1/tenants/{seqNo}`
- `POST /api/v1/tenants/{seqNo}/activate`
- `POST /api/v1/tenants/{seqNo}/secret/reveal` — re-auth + one-time reveal of stored client secret
- `POST /api/v1/tenants/{seqNo}/sync` — live Graph metrics/health refresh
- `GET/POST/PATCH/DELETE /api/v1/tenants/{seqNo}/users`
- `GET /api/v1/tenants/{seqNo}/licenses`
- `POST /api/v1/tenants/{seqNo}/licenses/assign`
- `GET/POST/DELETE /api/v1/tenants/{seqNo}/domains`
- `POST /api/v1/tenants/{seqNo}/domains/{domain}/verify`
- `GET /api/v1/tenants/{seqNo}/privileged-users`
- `GET /api/v1/tenants/{seqNo}/applications`
- `POST /api/v1/tenants/{seqNo}/applications/{appId}/add-secret` — create an additional secret, returned once
- `POST /api/v1/tenants/{seqNo}/applications/{appId}/rotate-secret`
- `GET /api/v1/overview`
- `GET /api/v1/overview/history` — portfolio daily snapshots
- `GET /api/v1/tenants/{seqNo}/metrics/history` — tenant daily snapshots
- `GET /api/v1/audit` — persisted audit events
- `GET /api/v1/notifications`, `POST /notifications/read`, `POST /notifications/read-all`
- `GET /api/v1/settings`, `PATCH /settings`, `POST /settings/reset`
- `GET/POST/DELETE /api/v1/tenants/{seqNo}/invitations`, `POST /invitations/{id}/revoke`
- `GET /api/v1/reports`, `POST /reports/run`, `GET /reports/runs/{seqNo}/download`, `GET /reports/export/{license|users|audit}`
- `POST /api/v1/tenants/{seqNo}/jobs`, `GET /jobs`, `GET /jobs/{id}`, cancel/retry/result/delete

Wired in the UI:

- Login gate and session handling, with first-time administrator setup on an empty database
- Public invitation redemption page at `/app/refer?inviteCd=...`
- Dashboard KPIs/alerts from backend tenants
- Tenant list, tenant create/edit/delete/validate, tenant health, live sync action
- Tenant activation (`POST /activate`) from the topbar, tenant list, tenant detail, and Users page
- Tenant Detail → Reveal secret: re-enter the current admin password to reveal the stored `ta_office_info.secretId` once; audited and not persisted in frontend state
- Users list, create, enable/disable, delete
- User drawer Profile tab: full profile editing (name, job, department, office, company, employee fields, phones, usage location, language, address)
- Users / Administrators role view switch (URL `?role=`), plus an All privileged roles card from `/privileged-users`
- User role changes (`PATCH /users/{id}`) and license assign/remove (`POST /licenses/assign`, including bulk)
- Server-side user pagination/search with `page/size/q/status/role/license`; URL keeps the filters
- Licensing SKU read, license-filtered user links, and license assignment
- Domains read plus Add / Verify / Delete
- Applications list, credential validation, add-secret (one-time reveal), secret rotation, and real permission diff check
- Applications create/delete (non-configured apps), non-configured credential deletion, protected configured app
- Tenant Detail → Applications tab uses the same real `/applications` data
- Tenant Detail → Usage: Exchange/OneDrive Graph usage summaries + CSV
- Reports: Health / License / User / Audit CSV downloads
- Alert center at `/app/alerts` (notification aggregation)
- RBAC ADMIN/OPERATOR/VIEWER, platform users, capabilities, and Step-up for high-risk actions
- Domain DNS summary and Cloudflare zone status
- Daily snapshot history for the Dashboard license/user charts
- Persisted audit events in Dashboard, Tenant Detail, User Drawer, and the Operations audit table
- Real Job Center with polling, cancel, retry, and result download
- Real report history, health report runs, and CSV download
- Real invitation creation/revocation and copy link
- Real system configuration editor, integration status, and reset action
- Real notification center with read/read-all
- Backend/API indicator in the sidebar

Remaining backend work / intentionally not wired:

- `GET /overview` — Dashboard intentionally aggregates `/tenants` because it needs per-tenant tags for alert drill-down; `/overview` is reserved for lightweight portfolio clients
- `GET /tenants/{seqNo}` — the UI uses the `/tenants` list DTO for now
- MFA / conditional access / invitation email — deferred
- Cloudflare DNS automation — intentionally not implemented

Still intentionally limited:

- Dashboard OneDrive / Exchange usage charts
- Cloudflare automation (zone status is real; binding/writing DNS is not)
- Command-palette user search, topbar Create/Help/Profile
- Notification read-state cleanup/archival

## Tests / release checks

Playwright smoke tests live in `web/e2e/` and run against the demo stack:

```bash
# From the repository root: starts demo stack, runs tests, tears down the stack
./scripts/e2e-demo.sh

# Or run Playwright directly against an existing instance
cd web
E2E_BASE_URL=http://127.0.0.1:18082 npx playwright test
```

The demo E2E covers login, dashboard, tenant switching, user create/disable/delete, route smoke, and theme persistence.

Read-only production-stack smoke:

```bash
./scripts/smoke-real.sh
```

This only logs in and issues GET requests; it never changes tenants, licenses, domains, or secrets.

Release/rollback checklist: `docs/release-checklist-2026-11.md`.

## Environment variables

```text
VITE_USE_MOCK=false     # enable backend mode
VITE_API_BASE=/api/v1   # same origin; Spring Boot serves both UI and API
```

The root `Dockerfile` builds the web app with mock mode disabled and copies `dist` into Spring Boot static resources. `web/Dockerfile` remains available for standalone frontend development.

## Structure

```text
src/
  api/          Fetch client and API base
  components/   App shell, design-system primitives, charts
  data/         Mock fallback data
  lib/          Auth, data, tenant, theme, i18n, toast, formatters
  pages/        Dashboard, tenants, users, licensing, reports, operations, settings
  styles/       Design tokens, global styles, app styles
```

## Notes

- The demo login uses a local H2 database in the `o365-data` Docker volume. The `demo` profile now requires `DEMO_MODE_ENABLED=true` and must not be used with production data.
- The legacy Thymeleaf/EasyUI panel has been removed. All administration goes through `/app/`; `/` redirects there.
- On an empty database, use **First-time setup** on the login screen to create the first administrator.
- Invitation links use `/app/refer?inviteCd=...` and redeem through the public API.
- `openjdk:11-jre-slim` was replaced with `eclipse-temurin:11-jre-jammy` because the former tag is no longer available.
- The i18n layer is currently a DOM translator (`src/lib/i18n.tsx`); move to `react-i18next` before production if full localization is needed.
