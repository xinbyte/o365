# Changelog

## 2.1.1 - 2026-11-30

### Backend Cleanup & Modularization
- Removed unused legacy `ValidateAppInfo` service.
- Migrated `GetOrganizationInfo` onto the unified `GraphClient` and Jackson `JsonNode`, completing 100% Graph API routing through `GraphClient`.
- Replaced all remaining `com.alibaba.fastjson2` usages (`TenantAdminService`, `GraphTenantDirectoryService`, `SendLoginMsgToWx`, `GetOrganizationInfo`) with Spring Boot's built-in Jackson `ObjectMapper` and removed the `fastjson2` dependency from `pom.xml`.
- Extracted `CloudflareDomainInspector` and `GraphApplicationService` out of `GraphTenantDirectoryService` (reducing it from 1,496 to 1,134 lines) and made user-delete retry delay configurable for fast testing.

### Frontend UI/UX Overhaul, Modularization & Tests
- Upgraded the visual design system (`tokens.css` + `polish.css`): refined Fluent 2 / obsidian light-dark color hierarchy, modern rounded radii (`6px` / `12px` / `16px`), soft layered shadows, frosted-glass topbar and modal/drawer backdrops, tactile button/input focus rings, KPI hover polish, and a reusable `Skeleton` loading primitive.
- Upgraded `AppShell` ergonomics: full keyboard navigation (`↑`/`↓`/`Enter`) and quick actions (theme, language, sidebar) in the `⌘K` command palette, click-outside + `Escape` dismissal for tenant switcher and notifications, persisted sidebar collapse state, desktop topbar breadcrumb pill, and `v2.1.1` footer badge.
- Added orthogonal **Fluent 2 Mica** frosted surface mode (`Classic` / `Mica`, independent of Light/Dark) with pure neutral base canvas and viewport-synchronized subtle drifting glow inside translucent panels, plus a dedicated topbar toggle and Settings selector.
- Fixed UI polish audit findings: added missing Chinese i18n keys, switched page entrance animation to opacity-only (preventing fixed modal/drawer offset), harmonized topbar control heights and 1200px breadcrumb breakpoint, migrated chart colors to theme-aware CSS variables, and elevated dark-mode floating overlays.
- Removed unused `web/src/pages/ResourcePages.tsx` barrel and enabled independent route-level Vite chunks in `App.tsx`.
- Split `web/src/lib/i18n.tsx` dictionary into `web/src/lib/i18n-zh.ts`.
- Split `web/src/pages/ResourcePages.tsx` into dedicated `LicensingPage.tsx`, `DomainsPage.tsx`, `ApplicationsPage.tsx`, and `InvitationsPage.tsx` modules (with barrel re-exports preserved).
- Extracted `UserDrawer.tsx` and `CreateUserModal.tsx` out of `web/src/pages/UsersPage.tsx`.
- Added backend unit tests (`GetOrganizationInfoTest`, `TenantAdminServiceTest`, `GraphApplicationServiceTest`) and frontend Vitest suites (`i18n.test.ts`, `format.test.ts`).

## 2.1.0 - 2026-11-27

### Added

- Spring Boot integration tests covering authentication, setup/password change,
  step-up, RBAC, interrupted jobs, and vault-locked invitation redemption.
- Vitest frontend tests for API error semantics and safe CSV/storage helpers.
- Flyway versioned schema migrations with an idempotent V2 upgrade path for
  pre-archive 2.0.x databases, including missing tables, columns, and indexes.
- Shared Graph HTTP/token stack for invitation user creation and tenant health
  scans, with redirect handling, bounded retries, and consistent error mapping.

### Changed

- Split the API controllers into tenant/user/domain/application/job,
  platform/settings, and operations/reporting modules while preserving all
  `/api/v1/**` routes.
- Updated version metadata to `2.1.0` across the application, frontend, Docker
  build, Graph user agent, and UI.
- Added pagination truncation metadata, bounded caches and fan-out pools, and
  stricter CI checks for backend and frontend builds.

### Fixed

- Replaced remaining `System.out` logging and cleared ThreadLocal Graph tokens
  after per-tenant scans.
- Added missing snapshot/notification indexes and validated existing-database
  upgrade startup paths.

## 2.0.1 - 2026-11-27

### Changed

- Bumped the application, frontend, container build, and Graph user-agent
  version metadata to `2.0.1`.
- Hardened same-origin and step-up filters, WeChat callback replay protection,
  rate limiting, and frontend session/vault error handling.
- Added bounded fan-out for Graph usage and directory queries, pagination
  truncation metadata, and a bound for the Cloudflare zone cache.
- Added missing snapshot and notification-read indexes, and cleaned up
  ThreadLocal Graph tokens and legacy logging.

### Fixed

- Fixed the `/overview/usage` thread-pool starvation/deadlock with four or more
  active tenants.
- Fixed report replacement so a token failure no longer deletes the previous
  report.
- Fixed business-level 401 responses incorrectly expiring the session.
- Fixed the admin-email overwrite when editing a tenant, the last-active-tenant
  archive case, and `*.onmicrosoft.com` new-user UPNs.

## 2.0.0 - 2026-11-22

### Added

- Single-container deployment: Spring Boot serves the React UI at `/app/` and
  the API at `/api/v1`, with optional native TLS.
- O365 v1 migration import for `export_app_info.csv` with preview, UTF-8 /
  GB18030 detection, duplicate protection, encrypted secrets, admin-only
  authorization, and step-up confirmation.
- One-click background sync for all tenants, with four-way tenant parallelism,
  progress reporting, per-tenant failure isolation, and Job Center tracking.
- Tenant metric sync records the primary domain returned by Microsoft Graph and
  uses it in tenant lists after the next sync.
- User lists and the privileged-roles view include every activated Entra ID
  directory role, not only the four static role templates.
- Tenant health distinguishes SharePoint Online being unavailable from a tenant
  that has no SharePoint subscription plan.
- Tenant archive and restore actions. Archived tenants are hidden from the
  dashboard, tenant switcher, bulk sync, notifications, and usage portfolio,
  while retaining credentials and metric history for later restore.
- More specific tenant credential validation errors with sanitized Microsoft
  Entra ID `AADSTS` and Graph error reasons.

### Changed

- Upgraded to Spring Boot 3.5 and Java 17.
- Migrated Jakarta EE packages and Spring Security configuration.
- Replaced legacy fastjson with fastjson2 and removed unused MySQL/Oracle drivers.
- Updated H2 to the 2.x line and migrated seed SQL to `current_timestamp`.
- Updated the React toolchain and React Router.
- New Microsoft 365 users now require an explicit password; the shared default
  password fallback was removed.
- Native TLS now requires an explicit keystore password.
- Rate limiting uses the closest proxy-provided forwarder address instead of
  the client-controlled first `X-Forwarded-For` value.
- Direct HTTP is now the secure default for proxy headers:
  `FORWARD_HEADERS_STRATEGY=none` and `TRUST_FORWARDED_HEADERS=false`.
  Reverse-proxy deployments must explicitly enable both.
- Default persistence is a host bind mount at `./data`, not a Docker named
  volume.
- Installation examples and Compose pin `xinb/o365:2.0.0` instead of the mutable
  `latest` tag; `latest` is still published for convenience.
- Fixed the frontend mock data directory being ignored by Git, which broke clean
  clones and Docker builds.
- Removed internal planning notes, historical status logs, and the WeChat setup
  document containing sensitive screenshots.
- Added security, contribution, third-party notice, deployment, migration, and
  release documentation.
- Replaced the old Sonar-dependent workflow with a build workflow that runs the
  frontend, backend, Docker build, and Compose validation.

### Fixed

- Hardened authentication, session revalidation, origin checks, step-up
  enforcement, and secret-reveal rate limiting.
- Added envelope encryption for tenant secrets and sensitive settings. The
  vault remains locked after restart until an authorized administrator signs in.
- Fixed selection consistency when archiving or deleting the active tenant.
- Excluded archived tenants from overview totals, portfolio history, usage
  reports, notifications, scheduled reports, and bulk sync.
- Fixed administrator role display for roles such as Exchange, SharePoint,
  Teams, and Helpdesk Administrator.
- Fixed the unsupported `$top` parameter that caused directory role member
  queries to return no roles.
- Fixed Graph usage-report downloads by following the report redirect and added
  finite connect/read timeouts to Graph, identity, WeChat, and invitation HTTP
  clients.
- Fixed first-boot seed initialization so `ta_master_cd` is populated on a clean
  database without requiring a second restart.
- Serialized same-tenant metric syncs, protected active jobs from delete/retry,
  cached portfolio usage summaries, raised the H2 pool default, and added a
  global per-IP login rate limit.
- Fixed step-up and secret-reveal password errors incorrectly expiring the
  session. Step-up-protected actions now retry automatically after verification.
- Restricted Microsoft 365 user creation and directory-role changes to
  administrators with step-up confirmation.
- Preserved the stored admin email when editing a tenant, blocked archiving the
  last active tenant, and fixed new-user UPNs for `*.onmicrosoft.com` tenants.
- Added an administrator password-change form and translated the O365 v1 import
  workflow, sync/archive messages, and other new controls.
- Masked sensitive settings `decode` values, cleared transient password state on
  modal close, and recovered one-time secrets returned by non-configured app
  rotation.
- Added non-root startup hardening (umask), TLS SAN generation, bundled license
  notices, and broader Docker/build-context ignores for credential exports and
  local agent files.
- Fixed E3 student license friendly names.
- Fixed tenant switching so the current page is preserved.
- Fixed tenant edit access on the detail page and aligned it with ADMIN-only
  backend authorization.

### Known limitations

- No MFA, conditional access, or user-risk policies.
- No invitation email delivery.
- No Cloudflare DNS writes.
- H2 schema updates use Hibernate `ddl-auto=update`, not a full migration tool.
- Job and rate-limit state are in-memory and intended for a single instance.
- The dashboard Administrators KPI counts active Global Administrators; user
  lists show all activated directory roles.
- The Docker Hub image must be published separately from the source release.
