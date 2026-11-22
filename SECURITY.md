# Security Policy

## Supported versions

Security fixes are provided for the current `2.x` line. Older tags and the
legacy EasyUI image are not supported.

## Reporting a vulnerability

Please do not open a public issue containing credentials, tenant IDs, user
data, screenshots with secrets, or reproduction steps that expose a live
tenant.

Report privately to the maintainer listed in the repository profile, or use
the repository's private security advisory feature:
<https://github.com/xinbyte/o365/security/advisories/new>. Include:

- affected version or commit;
- deployment mode (local, reverse proxy, native TLS);
- a minimal description and impact;
- whether any real tenant or secret was exposed.

Do not test against tenants you do not own. Do not rotate or use credentials
found in old commits or documentation.
O365 v1 import files contain tenant client secrets. Upload them only over a
trusted connection, do not leave them in shared storage, and delete them after
migration.

## Threat model

O365 Admin is a high-privilege, self-hosted administration panel. It can:

- create, modify, disable, and delete Microsoft 365 users;
- assign licenses and administrator roles;
- read and rotate application credentials;
- read usage and audit reports for connected tenants.

It is **not** designed as a public multi-tenant SaaS. There is no MFA,
conditional access, user-risk evaluation, or per-tenant isolation boundary
beyond the application's own authorization checks.

## Deployment guidance

- Put the app behind HTTPS and restrict access with a VPN, zero-trust proxy,
  or IP allowlist.
- Do not expose port `18081` directly to the internet.
- Set `SESSION_COOKIE_SECURE=true` when HTTPS is terminated by a proxy.
- Keep `TRUST_FORWARDED_HEADERS=false` and `FORWARD_HEADERS_STRATEGY=none`
  unless the app is behind a trusted proxy that overwrites all `X-Forwarded-*`
  headers. Never enable forwarded-header trust for direct HTTP exposure.
- Set a strong `TLS_KEY_STORE_PASSWORD` before enabling native TLS.
- Complete first-time setup on an empty database in a controlled network.
- Back up the host bind mount (`./data` by default) and protect it as
  sensitive data. Tenant client secrets,
  Cloudflare keys, and WeChat secrets are stored with envelope encryption in
  the local database. The data-encryption key is wrapped by administrator
  passwords, so back up the database and keep at least one administrator
  password recoverable; losing every administrator password makes encrypted
  data unrecoverable.
- The vault is locked after every restart. An administrator with a wrapped DEK
  must sign in before Graph operations, scheduled reports, or secret reads can
  run.
- Use a dedicated Microsoft Entra application with the least permissions
  your workflows require. Do not reuse a personal or unrelated app.
- Review audit logs and rotate tenant credentials on a schedule.

## Secret handling

If a secret has ever been committed, treat it as exposed even if the file was
later deleted. Remove it from the current tree, rewrite repository history
before public release, and rotate the credential outside this repository.
The current release tree is kept free of live credentials and private keys.
Older development history must not be published as-is; use a clean release
branch or a fresh repository.
