#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://127.0.0.1:18081}"
USERNAME="${SMOKE_USERNAME:-admin}"
PASSWORD="${SMOKE_PASSWORD:-}"
CURL_INSECURE="${CURL_INSECURE:-false}"

if [ -z "$PASSWORD" ]; then
  echo "Set SMOKE_PASSWORD for the target instance." >&2
  exit 1
fi

CURL_OPTS=(-s --connect-timeout 5 --max-time 20)
if [ "$CURL_INSECURE" = "true" ]; then
  CURL_OPTS+=(-k)
fi

COOKIE="$(mktemp)"
trap 'rm -f "$COOKIE"' EXIT

echo "O365 Admin read-only smoke: $BASE_URL"

web_code="$(curl "${CURL_OPTS[@]}" -o /dev/null -w '%{http_code}' "$BASE_URL/app/")"
if [ "$web_code" != "200" ]; then
  echo "FAIL web /app/ -> $web_code" >&2
  exit 1
fi
echo "PASS web /app/"

login_payload="$(SMOKE_USER="$USERNAME" SMOKE_PASS="$PASSWORD" python3 -c 'import json, os; print(json.dumps({"username": os.environ["SMOKE_USER"], "password": os.environ["SMOKE_PASS"]}))')"
login_code="$(printf '%s' "$login_payload" | curl "${CURL_OPTS[@]}" -c "$COOKIE" -H 'Content-Type: application/json' \
  --data-binary @- -o /dev/null -w '%{http_code}' "$BASE_URL/api/v1/auth/login")"
if [ "$login_code" != "200" ]; then
  echo "FAIL login -> $login_code" >&2
  exit 1
fi
echo "PASS login"

tenants_json="$(curl "${CURL_OPTS[@]}" -b "$COOKIE" "$BASE_URL/api/v1/tenants")"
first_tenant_id="$(printf '%s' "$tenants_json" | python3 -c 'import json, sys
try:
    d = json.load(sys.stdin).get("data") or []
    print(d[0].get("seqNo") or d[0].get("id") or "" if d else "")
except Exception:
    print("")')"

paths=(
  "/api/v1/auth/me"
  "/api/v1/tenants"
  "/api/v1/overview"
  "/api/v1/overview/history"
  "/api/v1/audit"
  "/api/v1/notifications"
  "/api/v1/jobs"
  "/api/v1/reports"
  "/api/v1/settings"
)

if [ -n "$first_tenant_id" ]; then
  paths+=(
    "/api/v1/tenants/$first_tenant_id"
    "/api/v1/tenants/$first_tenant_id/users?page=1&size=10"
    "/api/v1/tenants/$first_tenant_id/licenses"
    "/api/v1/tenants/$first_tenant_id/domains"
    "/api/v1/tenants/$first_tenant_id/applications"
    "/api/v1/tenants/$first_tenant_id/privileged-users"
    "/api/v1/tenants/$first_tenant_id/invitations"
    "/api/v1/tenants/$first_tenant_id/metrics/history"
  )
else
  echo "SKIP tenant-scoped checks (no tenants configured)"
fi

for path in "${paths[@]}"; do
  code="$(curl "${CURL_OPTS[@]}" -b "$COOKIE" -o /dev/null -w '%{http_code}' "$BASE_URL$path")"
  if [ "$code" != "200" ]; then
    echo "FAIL $path -> $code" >&2
    exit 1
  fi
  echo "PASS $path"
done

echo "All read-only smoke checks passed."
