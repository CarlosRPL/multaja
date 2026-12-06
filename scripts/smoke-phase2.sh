#!/usr/bin/env bash
# Phase 2 smoke test: checks ROADMAP Phase 2 success criteria 1-4 through the web origin (nginx -> gateway).
# Usage: bash scripts/smoke-phase2.sh [--resilience]
#   --resilience  also stops usuario-service, asserts the 503 + nothing persisted, restarts it and asserts recovery.
# Idempotent: every run creates new notifications and asserts only relative to ids it created or to seeded ids 1-5
# and, since Phase 3, to seeded ids 101-103 (101 CONTESTADA, 102 and 103 ENCERRADA), so the status filters are
# checked against real CONTESTADA and ENCERRADA rows instead of passing on an empty list.
# --resilience acts on the Compose project of the current directory; export COMPOSE_PROJECT_NAME to target a stack
# that was started with -p.
# GATEWAY_PORT is not used here: every call goes through http://localhost:3000/api, the same path the browser uses.
set -uo pipefail

cd "$(dirname "$0")/.."
WEB="http://localhost:3000"
API="$WEB/api"
FAILS=0
MODE="${1:-}"
mkdir -p build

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
# pyok <json> <python-expr> [N]: exit 0 when the expression (using d = parsed JSON, N = int) is truthy
pyok() { python3 -c 'import sys,json
d=json.loads(sys.argv[1])
N=int(sys.argv[3]) if len(sys.argv) > 3 and sys.argv[3] else 0
sys.exit(0 if eval(sys.argv[2]) else 1)' "$1" "$2" "${3:-}"; }
# pyok2 <json1> <json2> <python-expr>: d = first JSON, e = second JSON
pyok2() { python3 -c 'import sys,json
d=json.loads(sys.argv[1])
e=json.loads(sys.argv[2])
sys.exit(0 if eval(sys.argv[3]) else 1)' "$1" "$2" "$3"; }

login() { curl -s -X POST -H 'Content-Type: application/json' -d "{\"email\":\"$1\",\"senha\":\"$2\"}" "$API/auth/login"; }
token_of() { login "$1" "$2" | json token 2>/dev/null; }
# get <token> <path-with-query>: body only
get() { curl -s -H "Authorization: Bearer $1" "$API$2"; }
# get_code <token> <path-with-query>: status only
get_code() { code -H "Authorization: Bearer $1" "$API$2"; }
# post_notif <token> <json-body> <outfile>: prints the HTTP status, saves the body
post_notif() { curl -s -o "$3" -w '%{http_code}' -X POST -H "Authorization: Bearer $1" -H 'Content-Type: application/json' -d "$2" "$API/notificacoes"; }
list_len() { get "$ADMIN" /notificacoes | python3 -c 'import sys,json; print(len(json.load(sys.stdin)))'; }

HOJE=$(TZ=America/Fortaleza date +%F)
AMANHA=$(TZ=America/Fortaleza date -d tomorrow +%F)

echo "== Readiness =="
READY=0
for _ in $(seq 1 60); do
  ADMIN=$(token_of admin@multaja.com admin123)
  if [ -n "${ADMIN:-}" ] && [ "$(get_code "$ADMIN" /notificacoes)" = "200" ]; then READY=1; break; fi
  sleep 2
done
check "stack ready: admin login and GET /api/notificacoes -> 200 within 120 s" expect_eq "$READY" "1"
if [ "$READY" != "1" ]; then
  echo "SMOKE PHASE 2: 1 CHECK(S) FAILED"
  exit 1
fi
JOAO=$(token_of joao@multaja.com 123456)
MARIA=$(token_of maria@multaja.com 123456)
CARLOS=$(token_of carlos@multaja.com 123456)
check "all four logins returned a token" test -n "$ADMIN" -a -n "$JOAO" -a -n "$MARIA" -a -n "$CARLOS"

echo "== Seed =="
TIPOS=$(get "$ADMIN" /tipos-infracao)
check "tipos-infracao returns the 6 seed names in order" pyok "$TIPOS" \
  "[t['nome'] if isinstance(t, dict) else t for t in d] == ['Barulho excessivo','Animais em área comum','Descarte irregular de lixo','Estacionamento irregular','Obras fora do horário','Uso indevido de área comum']"
LISTA0=$(get "$ADMIN" /notificacoes)
check "admin list contains seeded ids 1-5" pyok "$LISTA0" "{1,2,3,4,5} <= {n['id'] for n in d}"
check "notification 5 is Apto 202 owned by Maria (proprietarioId 3)" pyok "$LISTA0" \
  "[n for n in d if n['id']==5][0]['unidadeCodigo']=='Apto 202' and [n for n in d if n['id']==5][0]['proprietarioId']==3"

echo "== SC1: register =="
POST_BODY="{\"unidadeId\":2,\"tipoInfracaoId\":2,\"descricao\":\"Smoke fase 2 $(date +%s)\",\"dataOcorrencia\":\"$HOJE\"}"
POST_CODE=000
for _ in $(seq 1 30); do
  POST_CODE=$(post_notif "$ADMIN" "$POST_BODY" build/smoke2-post.json)
  [ "$POST_CODE" != "503" ] && break
  sleep 2
done
POST_JSON=$(cat build/smoke2-post.json)
check "admin POST /notificacoes -> 201" expect_eq "$POST_CODE" "201"
NEW=$(echo "$POST_JSON" | json id 2>/dev/null || echo 0)
check "created notification has an id" test "$NEW" -gt 0
check "created status is PENDENTE" pyok "$POST_JSON" "d['status']=='PENDENTE'"
check "created proprietarioId is the unit owner (2, Joao)" pyok "$POST_JSON" "d['proprietarioId']==2"
check "created unidadeCodigo is Apto 102" pyok "$POST_JSON" "d['unidadeCodigo']=='Apto 102'"
check "created dataRegistro is non-empty" pyok "$POST_JSON" "bool(d['dataRegistro'])"
check "created contestacaoEmAberto is false" pyok "$POST_JSON" "d['contestacaoEmAberto'] is False"
LISTA=$(get "$ADMIN" /notificacoes)
check "new id is first in the admin list" pyok "$LISTA" "d[0]['id']==N" "$NEW"

echo "== SC2: list and filters =="
check "every admin row has the 6 display fields" pyok "$LISTA" \
  "all(all(k in n for k in ('unidadeCodigo','tipoInfracaoNome','dataOcorrencia','dataRegistro','status','contestacaoEmAberto')) for n in d)"
check "admin list is ordered by (dataRegistro, id) descending" python3 -c '
import sys,json,re
from datetime import datetime
d=json.loads(sys.argv[1])
def ts(s):
    s=s.replace("Z","+00:00")
    s=re.sub(r"\.(\d{1,6})\d*", lambda m: "."+m.group(1).ljust(6,"0"), s)
    return datetime.fromisoformat(s)
keys=[(ts(n["dataRegistro"]), n["id"]) for n in d]
sys.exit(0 if keys == sorted(keys, reverse=True) else 1)' "$LISTA"
F_UNI=$(get "$ADMIN" "/notificacoes?unidadeId=2")
check "?unidadeId=2 non-empty, only unit 2, contains NEW" pyok "$F_UNI" "len(d)>0 and all(n['unidadeId']==2 for n in d) and N in [n['id'] for n in d]" "$NEW"
F_ST=$(get "$ADMIN" "/notificacoes?status=PENDENTE")
check "?status=PENDENTE only PENDENTE, contains NEW" pyok "$F_ST" "all(n['status']=='PENDENTE' for n in d) and N in [n['id'] for n in d]" "$NEW"
F_AND=$(get "$ADMIN" "/notificacoes?unidadeId=2&status=PENDENTE")
check "?unidadeId=2&status=PENDENTE is an intersection and contains NEW" pyok "$F_AND" "all(n['unidadeId']==2 and n['status']=='PENDENTE' for n in d) and N in [n['id'] for n in d]" "$NEW"
F_ENC=$(get "$ADMIN" "/notificacoes?unidadeId=2&status=ENCERRADA")
check "guard: ?unidadeId=2&status=ENCERRADA honors status (excludes NEW, only ENCERRADA)" pyok "$F_ENC" "all(n['status']=='ENCERRADA' for n in d) and N not in [n['id'] for n in d]" "$NEW"
check "unfiltered list has at least 2 ENCERRADA rows including seeded 102 and 103" pyok "$LISTA" \
  "len([n for n in d if n['status']=='ENCERRADA'])>=2 and {102,103} <= {n['id'] for n in d if n['status']=='ENCERRADA'}"
F_ENC_ALL=$(get "$ADMIN" "/notificacoes?status=ENCERRADA")
check "?status=ENCERRADA returns exactly the ENCERRADA ids of the unfiltered list and contains 102 and 103" pyok2 "$F_ENC_ALL" "$LISTA" \
  "{n['id'] for n in d} == {n['id'] for n in e if n['status']=='ENCERRADA'} and {102,103} <= {n['id'] for n in d}"
F_ENC_U1=$(get "$ADMIN" "/notificacoes?unidadeId=1&status=ENCERRADA")
check "?unidadeId=1&status=ENCERRADA is non-empty, only unit 1 and ENCERRADA, contains 102" pyok "$F_ENC_U1" \
  "len(d)>0 and all(n['unidadeId']==1 and n['status']=='ENCERRADA' for n in d) and 102 in [n['id'] for n in d]"
F_CONT=$(get "$ADMIN" "/notificacoes?status=CONTESTADA")
check "?status=CONTESTADA returns exactly the CONTESTADA ids of the unfiltered list, all with contestacaoEmAberto true" pyok2 "$F_CONT" "$LISTA" \
  "{n['id'] for n in d} == {n['id'] for n in e if n['status']=='CONTESTADA'} and all(n['contestacaoEmAberto'] is True for n in d)"
check "contestacaoEmAberto equals (status == CONTESTADA) on every row, with PENDENTE and ENCERRADA rows present" pyok "$LISTA" \
  "{'PENDENTE','ENCERRADA'} <= {n['status'] for n in d} and all(n['contestacaoEmAberto'] == (n['status']=='CONTESTADA') for n in d)"
check "?status=FOO -> 400" expect_eq "$(get_code "$ADMIN" "/notificacoes?status=FOO")" "400"

echo "== SC3: owner of the unit =="
J_MIN=$(get "$JOAO" /notificacoes/minhas)
check "Joao /minhas contains NEW, 1 and 2" pyok "$J_MIN" "{N,1,2} <= {n['id'] for n in d}" "$NEW"
check "Joao /minhas shows both Apto 101 and Apto 102" pyok "$J_MIN" "{'Apto 101','Apto 102'} <= {n['unidadeCodigo'] for n in d}"
check "Joao /minhas has only proprietarioId 2" pyok "$J_MIN" "all(n['proprietarioId']==2 for n in d)"
check "Joao GET /notificacoes/NEW -> 200" expect_eq "$(get_code "$JOAO" "/notificacoes/$NEW")" "200"

echo "== SC4: isolation and roles =="
M_MIN=$(get "$MARIA" /notificacoes/minhas)
check "Maria /minhas does not contain NEW" pyok "$M_MIN" "N not in [n['id'] for n in d]" "$NEW"
check "Maria /minhas has only proprietarioId 3" pyok "$M_MIN" "len(d)>0 and all(n['proprietarioId']==3 for n in d)"
check "Maria GET /notificacoes/NEW -> 404" expect_eq "$(get_code "$MARIA" "/notificacoes/$NEW")" "404"
MSG_FOREIGN=$(get "$MARIA" "/notificacoes/$NEW" | json message 2>/dev/null)
MSG_MISSING=$(get "$MARIA" "/notificacoes/999999" | json message 2>/dev/null)
check "foreign-id 404 message equals missing-id 404 message" test -n "$MSG_FOREIGN" -a "$MSG_FOREIGN" = "$MSG_MISSING"
C_MIN=$(get "$CARLOS" /notificacoes/minhas)
check "Carlos /minhas has only proprietarioId 4" pyok "$C_MIN" "len(d)>0 and all(n['proprietarioId']==4 for n in d)"
check "owner GET /notificacoes -> 403" expect_eq "$(get_code "$JOAO" /notificacoes)" "403"
check "owner POST /notificacoes -> 403" expect_eq "$(post_notif "$JOAO" "$POST_BODY" /dev/null)" "403"
check "owner GET /tipos-infracao -> 403" expect_eq "$(get_code "$JOAO" /tipos-infracao)" "403"
check "no token on /notificacoes/minhas -> 401" expect_eq "$(code "$API/notificacoes/minhas")" "401"
check "admin DELETE /notificacoes/NEW -> 403" expect_eq "$(code -X DELETE -H "Authorization: Bearer $ADMIN" "$API/notificacoes/$NEW")" "403"
check "admin PUT /notificacoes/NEW -> 403" expect_eq "$(code -X PUT -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' -d '{}' "$API/notificacoes/$NEW")" "403"
FORGED=$(curl -s -H "Authorization: Bearer $MARIA" -H 'X-User-Id: 2' -H 'X-User-Role: ADMIN' "$API/notificacoes/minhas")
check "Maria token + forged X-User-Id/Role still returns only proprietarioId 3" pyok "$FORGED" "len(d)>0 and all(n['proprietarioId']==3 for n in d)"
BAD_UNIT="{\"unidadeId\":9999,\"tipoInfracaoId\":1,\"descricao\":\"Smoke unidade inexistente\",\"dataOcorrencia\":\"$HOJE\"}"
BAD_UNIT_CODE=$(post_notif "$ADMIN" "$BAD_UNIT" build/smoke2-bad.json)
check "unknown unit -> 400" expect_eq "$BAD_UNIT_CODE" "400"
check "unknown unit message is 'Unidade não encontrada.'" expect_eq "$(json message < build/smoke2-bad.json 2>/dev/null)" "Unidade não encontrada."
BAD_DATE="{\"unidadeId\":1,\"tipoInfracaoId\":1,\"descricao\":\"Smoke data futura\",\"dataOcorrencia\":\"$AMANHA\"}"
check "tomorrow's dataOcorrencia -> 400" expect_eq "$(post_notif "$ADMIN" "$BAD_DATE" /dev/null)" "400"

if [ "$MODE" = "--resilience" ]; then
  echo "== Resilience: usuario-service down =="
  RES_BODY="{\"unidadeId\":1,\"tipoInfracaoId\":1,\"descricao\":\"Smoke resiliencia $(date +%s)\",\"dataOcorrencia\":\"$HOJE\"}"
  C0=$(list_len)
  trap 'docker compose start usuario-service >/dev/null 2>&1' EXIT
  docker compose stop usuario-service >/dev/null 2>&1
  DOWN_CODE=000
  for _ in $(seq 1 30); do
    DOWN_CODE=$(post_notif "$ADMIN" "$RES_BODY" build/smoke2-down.json)
    [ "$DOWN_CODE" = "503" ] && break
    sleep 2
  done
  check "resilience: register with usuario-service down -> 503" expect_eq "$DOWN_CODE" "503"
  check "resilience: 503 message is 'Serviço de usuários indisponível, tente novamente.'" \
    expect_eq "$(json message < build/smoke2-down.json 2>/dev/null)" "Serviço de usuários indisponível, tente novamente."
  check "resilience: nothing persisted while down (list length unchanged)" expect_eq "$(list_len)" "$C0"
  docker compose start usuario-service >/dev/null 2>&1
  HEALTH=""
  for _ in $(seq 1 60); do
    HEALTH=$(docker compose ps usuario-service --format '{{.Health}}')
    [ "$HEALTH" = "healthy" ] && break
    sleep 2
  done
  check "resilience: usuario-service healthy again within 120 s" expect_eq "$HEALTH" "healthy"
  UP_CODE=000
  for _ in $(seq 1 45); do
    UP_CODE=$(post_notif "$ADMIN" "$RES_BODY" build/smoke2-up.json)
    [ "$UP_CODE" = "201" ] && break
    sleep 2
  done
  check "resilience: register recovers after restart -> 201" expect_eq "$UP_CODE" "201"
  check "resilience: list length is C0 + 1 after recovery" expect_eq "$(list_len)" "$((C0 + 1))"
fi

echo
if [ "$FAILS" -eq 0 ]; then
  echo "SMOKE PHASE 2: ALL CHECKS PASSED"
  exit 0
fi
echo "SMOKE PHASE 2: ${FAILS} CHECK(S) FAILED"
exit 1
