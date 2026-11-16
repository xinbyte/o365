#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PROJECT="o365-e2e"
COMPOSE_FILE="$ROOT/deploy/docker-compose.demo.yml"
BASE_URL="http://127.0.0.1:18082"
APP_URL="$BASE_URL/app/"

cleanup() {
  docker compose -p "$PROJECT" -f "$COMPOSE_FILE" down -v >/dev/null 2>&1 || true
}
trap cleanup EXIT

cd "$ROOT"

# The demo Compose uses the published image. Build it locally for E2E when it
# has not been pulled/built yet; do not push from the test script.
if ! docker image inspect vanyouseea/o365:latest >/dev/null 2>&1; then
  IMAGE=vanyouseea/o365:latest PUSH=false "$ROOT/scripts/build-image.sh"
fi

docker compose -p "$PROJECT" -f "$COMPOSE_FILE" up -d

echo "Waiting for demo stack at $APP_URL ..."
for _ in $(seq 1 60); do
  if curl -fsS -o /dev/null "$APP_URL"; then
    break
  fi
  sleep 2
done

if ! curl -fsS -o /dev/null "$APP_URL"; then
  echo "Demo stack did not become ready" >&2
  docker compose -p "$PROJECT" -f "$COMPOSE_FILE" logs --tail=80 >&2 || true
  exit 1
fi

echo "Waiting for backend auth endpoint ..."
for _ in $(seq 1 30); do
  if curl -s -o /dev/null -w '%{http_code}' "$BASE_URL/api/v1/auth/me" | grep -q '401\\|200'; then
    break
  fi
  sleep 2
done

cd "$ROOT/web"
E2E_BASE_URL="$BASE_URL" npx playwright test "$@"
