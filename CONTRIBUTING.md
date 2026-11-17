# Contributing

## Requirements

- JDK 17
- Maven 3.9+
- Node.js 22
- Docker with Compose (for container checks)

## Build and test

```bash
cd web
npm ci
npm run build

cd ..
mvn -B verify
docker build -t o365:local .
docker compose -f deploy/docker-compose.yml config
```

Playwright smoke tests use the demo stack:

```bash
./scripts/e2e-demo.sh
```

## Pull requests

- Keep changes focused and explain the user-visible behavior.
- Do not commit real tenant IDs, credentials, private keys, screenshots with
  secrets, or personal data.
- Do not add a shared default password for Microsoft 365 users. Require an
  explicit password or a per-user generated secret.
- Add or update translations for user-facing strings.
- Update documentation when changing configuration, security behavior, or
  deployment steps.
- Run the build and relevant tests before opening a pull request.

## Security issues

Do not open a public issue for a vulnerability or leaked credential. Follow
[SECURITY.md](SECURITY.md).
