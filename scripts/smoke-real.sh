#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://127.0.0.1:18081}"
USERNAME="${SMOKE_USERNAME:-admin}"
PASSWORD="${SMOKE_PASSWORD:-}"
if [ -z "$PASSWORD" ]; then
  echo "Set SMOKE_PASSWORD for the target instance." >&2
  exit 1
fi
COOKIE="$(mktemp)"
trap 'rm -f "$COOKIE"' EXIT

echo "O365 Admin read-only smoke: $BASE_URL"

web_code="$(curl -s -o /dev/null -w '%{http_code}' "$BASE_URL/app/")"
if [ "$web_code" != "200" ]; then
  echo "FAIL web /app/ -> $web_code" >&2
  exit 1
fi
echo "PASS web /app/"

login_code="$(curl -s -c "$COOKIE" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$USERNAME\",\"password\":\"$PASSWORD\"}" \
  -o /dev/null -w '%{http_code}' "$BASE_URL/api/v1/auth/login")"
if [ "$login_code" != "200" ]; then
  echo "FAIL login -> $login_code" >&2
  exit 1
fi
echo "PASS login"

paths=(
  "/api/v1/auth/me"
  "/api/v1/tenants"
  "/api/v1/tenants/1"
  "/api/v1/tenants/1/users?page=1&size=10"
  "/api/v1/tenants/1/licenses"
  "/api/v1/tenants/1/domains"
  "/api/v1/tenants/1/applications"
  "/api/v1/tenants/1/privileged-users"
  "/api/v1/tenants/1/invitations"
  "/api/v1/tenants/1/metrics/history"
  "/api/v1/overview"
  "/api/v1/overview/history"
  "/api/v1/audit"
  "/api/v1/notifications"
  "/api/v1/jobs"
  "/api/v1/reports"
  "/api/v1/settings"
)

for path in "${paths[@]}"; do
  code="$(curl -s -b "$COOKIE" -o /dev/null -w '%{http_code}' "$BASE_URL$path")"
  if [ "$code" != "200" ]; then
    echo "FAIL $path -> $code" >&2
    exit 1
  fi
  echo "PASS $path"
done

echo "All read-only smoke checks passed."
