#!/usr/bin/env bash
# Phase 1 smoke test: checks ROADMAP success criteria 1-5 through the web origin (nginx -> gateway).
# Usage: bash scripts/smoke-phase1.sh        (GATEWAY_PORT defaults to 8080)
# Targets the Compose project of the current directory; export COMPOSE_PROJECT_NAME for a stack started with -p (used by scripts/verify-fresh-clone.sh)
set -uo pipefail

cd "$(dirname "$0")/.."
GW_PORT="${GATEWAY_PORT:-8080}"
GW="http://localhost:${GW_PORT}"
WEB="http://localhost:3000"
EUREKA="http://127.0.0.1:8761"
SECRET="${JWT_SECRET:-multaja-dev-secret-change-me-0123456789abcdef}"
FAILS=0

check() {
  local name="$1"; shift
  if "$@" >/dev/null 2>&1; then echo "PASS: $name"; else echo "FAIL: $name"; FAILS=$((FAILS + 1)); fi
}
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
# json <field-path> reads JSON from stdin, e.g. json usuario.perfil
json() { python3 -c 'import sys,json
d=json.load(sys.stdin)
for k in sys.argv[1].split("."): d=d[k]
print(d)' "$1"; }
expect_eq() { [ "$1" = "$2" ]; }

login() { curl -s -X POST -H 'Content-Type: application/json' -d "{\"email\":\"$1\",\"senha\":\"$2\"}" "$WEB/api/auth/login"; }
login_code() { code -X POST -H 'Content-Type: application/json' -d "{\"email\":\"$1\",\"senha\":\"$2\"}" "$WEB/api/auth/login"; }

echo "== SC1: stack, health and published ports =="
PS=$(docker compose ps --format '{{.Service}} {{.Health}}')
check "9 services listed" expect_eq "$(echo "$PS" | wc -l | tr -d ' ')" "9"
check "all services healthy" expect_eq "$(echo "$PS" | grep -c ' healthy$')" "9"
PORTS=$(docker ps --filter label=com.docker.compose.project=${COMPOSE_PROJECT_NAME:-multaja} --format '{{.Ports}}' | tr ',' '\n' | grep -o '[0-9.]*:[0-9]*->' | sed 's/->//; s/^.*://' | sort -un | tr '\n' ' ')
check "published host ports are exactly 3000, ${GW_PORT}, 8761" expect_eq "$PORTS" "$(printf '%s\n' 3000 "$GW_PORT" 8761 | sort -un | tr '\n' ' ')"
check "eureka dashboard bound to 127.0.0.1:8761" expect_eq "$(docker compose port eureka-server 8761)" "127.0.0.1:8761"
check "usuario-service port 8081 unreachable from host" expect_eq "$(code --max-time 3 http://localhost:8081/actuator/health)" "000"
check "database port 5432 unreachable from host" expect_eq "$(code --max-time 3 http://localhost:5432/)" "000"

echo "== SC2: service discovery =="
APPS=$(curl -s -H 'Accept: application/json' "$EUREKA/eureka/apps")
for app in GATEWAY USUARIO-SERVICE NOTIFICACAO-SERVICE CONTESTACAO-SERVICE; do
  check "Eureka lists $app UP" python3 -c '
import sys,json
d=json.loads(sys.argv[2])["applications"]["application"]
a=[x for x in d if x["name"]==sys.argv[1]]
sys.exit(0 if a and any(i["status"]=="UP" for i in a[0]["instance"]) else 1)' "$app" "$APPS"
done
YML=spring-cloud/gateway/src/main/resources/application.yml
check "gateway has exactly 6 lb:// routes (3 API + 3 docs)" expect_eq "$(grep -cE '^\s+uri: lb://' "$YML")" "6"
check "gateway has no http:// route URI" expect_eq "$(grep -cE '^\s+uri: https?://' "$YML")" "0"

echo "== SC3: login through the web origin =="
ADMIN_JSON=$(login admin@multaja.com admin123)
OWNER_JSON=$(login joao@multaja.com 123456)
check "admin login -> ADMIN" expect_eq "$(echo "$ADMIN_JSON" | json usuario.perfil)" "ADMIN"
check "joao login -> PROPRIETARIO" expect_eq "$(echo "$OWNER_JSON" | json usuario.perfil)" "PROPRIETARIO"
check "wrong password -> 401" expect_eq "$(login_code joao@multaja.com errada)" "401"
check "unknown user -> 401" expect_eq "$(login_code ninguem@multaja.com 123456)" "401"
ADMIN=$(echo "$ADMIN_JSON" | json token)
OWNER=$(echo "$OWNER_JSON" | json token)

echo "== SC4: SPA deep links and 401 path =="
check "/admin/x -> 200 text/html" expect_eq "$(curl -s -o /dev/null -w '%{http_code} %{content_type}' $WEB/admin/x | cut -d';' -f1)" "200 text/html"
check "/proprietario -> 200 text/html" expect_eq "$(curl -s -o /dev/null -w '%{http_code} %{content_type}' $WEB/proprietario | cut -d';' -f1)" "200 text/html"
# tamper with the FIRST signature character (the last one only carries padding bits)
SIG_START=$(( ${#ADMIN} - 43 ))
FLIP=$([ "${ADMIN:$SIG_START:1}" = "A" ] && echo B || echo A)
TAMPERED="${ADMIN:0:$SIG_START}${FLIP}${ADMIN:$((SIG_START + 1))}"
check "tampered token on /api/auth/me -> 401" expect_eq "$(code -H "Authorization: Bearer $TAMPERED" $WEB/api/auth/me)" "401"
check "valid token on /api/auth/me -> 200" expect_eq "$(code -H "Authorization: Bearer $ADMIN" $WEB/api/auth/me)" "200"

echo "== SC5: gateway authentication and authorization =="
EXPIRED=$(python3 - "$SECRET" <<'PY'
import sys,hmac,hashlib,base64,json,time
b=lambda x: base64.urlsafe_b64encode(x).rstrip(b"=")
h=b(json.dumps({"alg":"HS256"}).encode())
now=int(time.time())
p=b(json.dumps({"sub":"1","perfil":"ADMIN","nome":"x","iat":now-7200,"exp":now-3600}).encode())
s=b(hmac.new(sys.argv[1].encode(),h+b"."+p,hashlib.sha256).digest())
print((h+b"."+p+b"."+s).decode())
PY
)
check "no token on /api/unidades -> 401" expect_eq "$(code $WEB/api/unidades)" "401"
check "garbage token -> 401" expect_eq "$(code -H 'Authorization: Bearer garbage' $WEB/api/unidades)" "401"
check "tampered admin token -> 401" expect_eq "$(code -H "Authorization: Bearer $TAMPERED" $WEB/api/unidades)" "401"
check "expired token -> 401" expect_eq "$(code -H "Authorization: Bearer $EXPIRED" $WEB/api/unidades)" "401"
check "owner token on /api/unidades -> 403" expect_eq "$(code -H "Authorization: Bearer $OWNER" $WEB/api/unidades)" "403"
check "admin token on /api/unidades -> 200" expect_eq "$(code -H "Authorization: Bearer $ADMIN" $WEB/api/unidades)" "200"
check "admin sees exactly 6 units" expect_eq "$(curl -s -H "Authorization: Bearer $ADMIN" $WEB/api/unidades | python3 -c 'import sys,json; print(len(json.load(sys.stdin)))')" "6"
FORGED=$(curl -s -H "Authorization: Bearer $OWNER" -H 'X-User-Id: 1' -H 'X-User-Role: ADMIN' $WEB/api/auth/me)
check "forged headers + owner token -> identity is owner id 2" expect_eq "$(echo "$FORGED" | json id)" "2"
check "forged headers + owner token -> role stays PROPRIETARIO" expect_eq "$(echo "$FORGED" | json perfil)" "PROPRIETARIO"
check "forged headers without token -> 401" expect_eq "$(code -H 'X-User-Id: 1' -H 'X-User-Role: ADMIN' $WEB/api/auth/me)" "401"
check "gateway direct port also rejects missing token" expect_eq "$(code $GW/api/unidades)" "401"

echo
if [ "$FAILS" -eq 0 ]; then
  echo "SMOKE PHASE 1: ALL CHECKS PASSED"
  exit 0
fi
echo "SMOKE PHASE 1: ${FAILS} CHECK(S) FAILED"
exit 1
