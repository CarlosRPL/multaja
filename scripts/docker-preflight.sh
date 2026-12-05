#!/usr/bin/env bash
# Stops before a Docker build when the Docker root filesystem is nearly full.
set -euo pipefail

ROOT=$(docker info --format '{{.DockerRootDir}}')
REQUIRED_GB=${REQUIRED_GB:-6}

if ! OUT=$(df -Pk "$ROOT" 2>/dev/null); then
  OUT=$(df -Pk "$(dirname "$ROOT")")
fi
FREE_KB=$(echo "$OUT" | awk 'NR==2 {print $4}')
FREE_GB=$(( FREE_KB / 1024 / 1024 ))

if [ "$FREE_GB" -lt "$REQUIRED_GB" ]; then
  echo "Insufficient disk space for Docker: ${FREE_GB} GB free at ${ROOT}, need >= ${REQUIRED_GB} GB. Run 'docker builder prune -f' / 'docker image prune -f' or move the Docker data-root to a larger filesystem (e.g. /home), then retry." >&2
  exit 1
fi
echo "Docker disk preflight OK: ${FREE_GB} GB free at ${ROOT}"
