#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
IMAGE="${IMAGE:-vanyouseea/o365:latest}"
PUSH="${PUSH:-true}"

cd "$ROOT"

echo "构建镜像: $IMAGE"
docker build -t "$IMAGE" .

if [ "$PUSH" = "true" ]; then
  echo "推送镜像: $IMAGE"
  docker push "$IMAGE"
else
  echo "PUSH=false，跳过推送"
fi
