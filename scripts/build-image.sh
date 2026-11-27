#!/usr/bin/env bash
set -euo pipefail

IMAGE="${IMAGE:-xinb/o365:2.1.0}"
# The current Alpine runtime base is amd64-only; override PLATFORMS after
# switching the base image to one that publishes an arm64 manifest.
PLATFORMS="${PLATFORMS:-linux/amd64}"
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
