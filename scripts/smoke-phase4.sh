#!/usr/bin/env bash
# Phase 4 smoke test (plan 04-01): proves ROADMAP Phase 4 SC2 / QUAL-03 (API docs of every service browsable)
# through the gateway port. Read-only: creates no data. Needs curl and python3.
# Usage: bash scripts/smoke-phase4.sh        (GATEWAY_PORT defaults to 8080)
# The service-local Swagger UI checks use `docker compose exec` on the Compose project of the current directory
# (export COMPOSE_PROJECT_NAME for a stack started with -p).
set -uo pipefail

cd "$(dirname "$0")/.."
mkdir -p build
GW="http://localhost:${GATEWAY_PORT:-8080}"
FAILS=0

check() {
  local name="$1"; shift
  if "$@" >/dev/null 2>&1; then echo "PASS: $name"; else echo "FAIL: $name"; FAILS=$((FAILS + 1)); fi
}
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
expect_eq() { [ "$1" = "$2" ]; }
# pyok <json> <python-expr>: exit 0 when the expression (d = parsed JSON) is truthy
pyok() { python3 -c 'import sys,json
d=json.loads(sys.argv[1])
sys.exit(0 if eval(sys.argv[2]) else 1)' "$1" "$2"; }

echo "== Readiness =="
READY=0
for _ in $(seq 1 60); do
  ok=1
  for svc in usuario notificacao contestacao; do
    [ "$(code "$GW/v3/api-docs/$svc")" = "200" ] || ok=0
  done
  if [ "$ok" = 1 ]; then READY=1; break; fi
  sleep 2
done
check "docs routes ready (all three documents answer 200)" expect_eq "$READY" "1"

echo "== Swagger UI on the gateway =="
check "/swagger-ui.html redirects (302) to /swagger-ui/index.html" bash -c '
  [ "$(curl -s -o /dev/null -w "%{http_code}" "$1/swagger-ui.html")" = 302 ] &&
  curl -s -o /dev/null -w "%{redirect_url}" "$1/swagger-ui.html" | grep -q "/swagger-ui/index.html"' _ "$GW"
check "/swagger-ui/index.html -> 200 text/html" bash -c '
  [ "$(curl -s -o /dev/null -w "%{http_code} %{content_type}" "$1/swagger-ui/index.html" | cut -c1-13)" = "200 text/html" ]' _ "$GW"
SC=$(curl -s "$GW/v3/api-docs/swagger-config")
check "swagger-config lists exactly the three service documents" pyok "$SC" \
  '{(x["name"],x["url"]) for x in d["urls"]}=={("usuario-service","/v3/api-docs/usuario"),("notificacao-service","/v3/api-docs/notificacao"),("contestacao-service","/v3/api-docs/contestacao")} and len(d["urls"])==3'

echo "== Service documents through the gateway (no token) =="
for svc in usuario notificacao contestacao; do
  case "$svc" in
    usuario) EXPECT='["/api/auth/login","/api/auth/me","/api/unidades"]' ;;
    notificacao) EXPECT='["/api/notificacoes","/api/notificacoes/{id}","/api/notificacoes/minhas","/api/tipos-infracao"]' ;;
    contestacao) EXPECT='["/api/contestacoes","/api/contestacoes/{id}/aceitar","/api/contestacoes/{id}/rejeitar","/api/contestacoes/notificacao/{notificacaoId}"]' ;;
  esac
  HDR=$(curl -s -o "build/smoke4-$svc.json" -w '%{http_code} %{content_type}' "$GW/v3/api-docs/$svc")
  DOC=$(cat "build/smoke4-$svc.json")
  check "$svc: 200 application/json" bash -c '[ "${1%%;*}" = "200 application/json" ]' _ "$HDR"
  check "$svc: info.title is $svc-service" pyok "$DOC" "d['info']['title']=='$svc-service'"
  check "$svc: servers[0].url is '/'" pyok "$DOC" "d['servers'][0]['url']=='/'"
  check "$svc: bearerAuth is an HTTP bearer scheme" pyok "$DOC" \
    "d['components']['securitySchemes']['bearerAuth']['type']=='http' and d['components']['securitySchemes']['bearerAuth']['scheme']=='bearer'"
  check "$svc: global security requires bearerAuth" pyok "$DOC" "{'bearerAuth':[]} in d.get('security',[])"
  check "$svc: every path starts with /api/" pyok "$DOC" "all(p.startswith('/api/') for p in d['paths'])"
  check "$svc: no /internal path" pyok "$DOC" "not any('/internal' in p for p in d['paths'])"
  check "$svc: expected paths present" pyok "$DOC" "set($EXPECT) <= set(d['paths'])"
done

echo "== Service-local Swagger UI (inside the Compose network) =="
for pair in usuario-service:8081 notificacao-service:8082 contestacao-service:8083; do
  svc="${pair%%:*}"; port="${pair##*:}"
  check "$svc serves its own Swagger UI on :$port" expect_eq \
    "$(docker compose exec -T "$svc" curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$port/swagger-ui/index.html" 2>/dev/null)" "200"
done

echo "== Default-deny intact =="
check "POST /v3/api-docs/usuario -> 401" expect_eq "$(code -X POST "$GW/v3/api-docs/usuario")" "401"
check "GET /v3/api-docs/notificacao/extra -> 404 or 401" bash -c 'c=$(curl -s -o /dev/null -w "%{http_code}" "$1/v3/api-docs/notificacao/extra"); [ "$c" = 404 ] || [ "$c" = 401 ]' _ "$GW"
GWDOC=$(curl -s "$GW/v3/api-docs")
check "gateway's own /v3/api-docs lists no paths" pyok "${GWDOC:-null}" "not (d or {}).get('paths')"
check "GET /internal/unidades/1 without a token -> 404 (no gateway route)" expect_eq "$(code "$GW/internal/unidades/1")" "404"
LOGIN=$(curl -s -X POST -H 'Content-Type: application/json' -d '{"email":"admin@multaja.com","senha":"admin123"}' "$GW/api/auth/login")
ADMIN=$(python3 -c 'import sys,json; print((json.loads(sys.argv[1]) or {}).get("token",""))' "${LOGIN:-null}" 2>/dev/null)
check "admin login through the gateway -> non-empty token (needed by the checks below)" test -n "$ADMIN"
# admin_code <path>: HTTP status of a GET with the admin token; prints nothing useful (and fails the check) without a token
admin_code() { [ -n "$ADMIN" ] && code -H "Authorization: Bearer $ADMIN" "$GW$1"; }
check "GET /internal/unidades/1 with an admin token -> 404 (no gateway route)" expect_eq "$(admin_code /internal/unidades/1)" "404"
check "GET /api/notificacoes without a token -> 401" expect_eq "$(code "$GW/api/notificacoes")" "401"
check "GET /actuator/circuitbreakers with an admin token -> 404" expect_eq "$(admin_code /actuator/circuitbreakers)" "404"
check "GET /actuator/env with an admin token -> 404" expect_eq "$(admin_code /actuator/env)" "404"

echo "== Auth still works =="
check "admin login through the gateway -> token issued" test -n "$ADMIN"
check "GET /api/auth/me with the admin token -> 200" expect_eq "$(code -H "Authorization: Bearer $ADMIN" "$GW/api/auth/me")" "200"

echo
if [ "$FAILS" -eq 0 ]; then
  echo "SMOKE PHASE 4: ALL CHECKS PASSED"
else
  echo "SMOKE PHASE 4: $FAILS CHECK(S) FAILED"
  exit 1
fi
