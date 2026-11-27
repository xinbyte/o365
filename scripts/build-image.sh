#!/usr/bin/env bash
set -euo pipefail

IMAGE="${IMAGE:-xinb/o365:2.1.0}"
PLATFORMS="${PLATFORMS:-linux/amd64,linux/arm64}"
PUSH="${PUSH:-false}"
TAG="${IMAGE##*:}"
if [ "$TAG" = "$IMAGE" ]; then
  TAG="2.1.0"
fi

if [ "$PUSH" = "true" ]; then
  docker buildx build --platform "$PLATFORMS" --build-arg VERSION="$TAG" -t "$IMAGE" --push .
else
  docker build --build-arg VERSION="$TAG" -t "$IMAGE" .
fi
