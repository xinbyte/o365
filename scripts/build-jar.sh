#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

command -v npm >/dev/null 2>&1 || { echo "需要 Node.js/npm" >&2; exit 1; }
command -v mvn >/dev/null 2>&1 || { echo "需要 Maven" >&2; exit 1; }

echo "构建前端 ..."
cd web
npm ci --no-audit --no-fund
VITE_USE_MOCK=false VITE_API_BASE=/api/v1 npm run build

echo "同步前端到 Spring Boot 静态目录 ..."
rm -rf "$ROOT/src/main/resources/static/app"
mkdir -p "$ROOT/src/main/resources/static"
cp -a dist "$ROOT/src/main/resources/static/app"

echo "构建后端 jar ..."
cd "$ROOT"
mvn -B -DskipTests package

echo "完成:"
ls -lh target/o365-*.jar
