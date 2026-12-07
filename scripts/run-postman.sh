#!/usr/bin/env bash
# Replays the committed Postman collection against the gateway with newman (QUAL-04).
# Usage: bash scripts/run-postman.sh        (GATEWAY_PORT honored, default 8080)
# Requires Docker, curl and python3. Nothing is installed on the host: newman runs only from the
# pinned image (see NEWMAN_IMAGE). It uses --network host, which works on Linux; on Docker Desktop import
# postman/MultaJa.postman_collection.json and postman/MultaJa.postman_environment.json into the Postman app instead.
# Every run creates its own notifications and disputes on the running stack (about 4 notifications and 3
# disputes, all closed by the end of the collection). Tokens are captured at run time and never printed.
# The CLI reporter is the only one used: a file reporter inside the container would write root-owned files
# into the repository, so postman/ is mounted read-only.
set -uo pipefail

cd "$(dirname "$0")/.."
GW="http://localhost:${GATEWAY_PORT:-8080}"
API="$GW/api"
NEWMAN_IMAGE="postman/newman:6.1.3-alpine"
mkdir -p build

# Warm-up (the first Feign call can take ~9 s and right after a restart Eureka can answer 503): admin login, then
# a throwaway notification for unit 1 until the gateway answers 201.
ONTEM=$(python3 -c 'from datetime import datetime, timedelta; from zoneinfo import ZoneInfo
print((datetime.now(ZoneInfo("America/Fortaleza")).date() - timedelta(days=1)).isoformat())')
BODY="{\"unidadeId\":1,\"tipoInfracaoId\":1,\"descricao\":\"Aquecimento do run-postman (dados de teste)\",\"dataOcorrencia\":\"$ONTEM\"}"
READY=0
echo "Aquecendo a stack em $GW (ate 60 s)..."
for _ in $(seq 1 30); do
  TOKEN=$(curl -s -X POST -H 'Content-Type: application/json' -d '{"email":"admin@multaja.com","senha":"admin123"}' "$API/auth/login" \
    | python3 -c 'import sys,json; print(json.load(sys.stdin)["token"])' 2>/dev/null || true)
  if [ -n "${TOKEN:-}" ]; then
    CODE=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
      -d "$BODY" --max-time 30 "$API/notificacoes")
    if [ "$CODE" = "201" ]; then READY=1; break; fi
  fi
  sleep 2
done
unset TOKEN
if [ "$READY" != "1" ]; then
  echo "POSTMAN: FAILED (stack not ready)"
  exit 1
fi

docker run --rm --network host -v "$PWD/postman":/etc/newman:ro "$NEWMAN_IMAGE" \
  run MultaJa.postman_collection.json -e MultaJa.postman_environment.json \
  --env-var baseUrl="$GW" --color off --timeout-request 30000
RC=$?
if [ "$RC" -eq 0 ]; then
  echo "POSTMAN: ALL REQUESTS PASSED"
  exit 0
fi
echo "POSTMAN: FAILED (newman exit $RC)"
exit "$RC"
