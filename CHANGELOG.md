# Changelog

## Unreleased

### Added

- Tenant health now distinguishes SharePoint Online being unavailable from a
  tenant that has no SharePoint subscription plan.
- Tenant archive and restore actions. Archived tenants are hidden from the
  dashboard, tenant switcher, bulk sync, notifications, and usage portfolio,
  while retaining their stored credentials and metrics for later restore.
- O365 v1 migration import for `export_app_info.csv` with preview, encoding
  detection, duplicate protection, encrypted secrets, admin-only authorization,
  and step-up confirmation.
- One-click background sync for all tenants from the dashboard.
- Tenant metric sync now records the primary domain returned by Microsoft Graph
  and uses it in tenant lists after the next sync.
- User lists and the privileged-roles view now include every activated Entra ID
  directory role, not only the four static role templates.

## 2.0.0

### Changed

- Upgraded to Spring Boot 3.5 and Java 17.
- Migrated Jakarta EE packages and Spring Security configuration.
- Replaced legacy fastjson with fastjson2 and removed unused MySQL/Oracle drivers.
- Updated H2 to the 2.x line and migrated seed SQL to `current_timestamp`.
- Updated the React toolchain and React Router to patched 6.x releases.
- New Microsoft 365 users now require an explicit password; the shared default
  password fallback was removed.
- Native TLS now requires an explicit keystore password.
- Rate limiting uses the closest proxy-provided forwarder address instead of
  the client-controlled first `X-Forwarded-For` value.
- Fixed the frontend mock data directory being ignored by Git, which broke clean
  clones and Docker builds.
- Removed internal planning notes, historical status logs, and the WeChat setup
  document containing sensitive screenshots.
- Added security, contribution, third-party notice, and release documentation.
- Replaced the old Sonar-dependent workflow with a build workflow that runs the
  frontend, backend, Docker build, and Compose validation.

### Known limitations

- No MFA, conditional access, or user-risk policies.
- No invitation email delivery.
- No Cloudflare DNS writes.
- H2 schema updates use Hibernate `ddl-auto=update`.
- The Docker Hub image must be published separately from the source release.
