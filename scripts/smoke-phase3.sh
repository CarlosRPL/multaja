#!/usr/bin/env bash
# Phase 3 smoke test: checks ROADMAP Phase 3 success criteria 1-4 through the web origin (nginx -> gateway).
# Usage: bash scripts/smoke-phase3.sh [--fresh] [--resilience]   (flags in any order)
#   --fresh       also asserts strict seed facts that hold only on an untouched volume (101 CONTESTADA, ids 1-4 PENDENTE, ...).
#   --resilience  also stops notificacao-service (an EXIT trap restarts it), asserts the 503 + nothing half-written,
#                 then starts it again and asserts recovery. It acts on the Compose project of the current directory;
#                 export COMPOSE_PROJECT_NAME to target a stack that was started with -p.
# Idempotent: every run creates its own notifications for Joao (unit 1) and reads seeded rows only through terminal states.
# Every call goes through http://localhost:3000/api (the path the browser uses), except the /internal/** isolation
# check, which hits the gateway directly on GATEWAY_PORT (default 8080).
# Tokens stay in shell variables and are never echoed.
set -uo pipefail

cd "$(dirname "$0")/.."
WEB="http://localhost:3000"
API="$WEB/api"
FAILS=0
FRESH=0
RESILIENCE=0
for arg in "$@"; do
  case "$arg" in
    --fresh) FRESH=1 ;;
    --resilience) RESILIENCE=1 ;;
    *) echo "unknown flag: $arg" >&2; exit 2 ;;
  esac
done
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
# post_json <token> <path> <json> <outfile>: prints the HTTP status, saves the body. An empty token sends no Authorization header.
post_json() {
  local auth=()
  [ -n "$1" ] && auth=(-H "Authorization: Bearer $1")
  curl -s -o "$4" -w '%{http_code}' -X POST "${auth[@]}" -H 'Content-Type: application/json' -d "$3" "$API$2"
}
# post_empty <token> <path> <outfile>: POST with no body at all (accept without justification)
post_empty() { curl -s -o "$3" -w '%{http_code}' -X POST -H "Authorization: Bearer $1" "$API$2"; }
# cj <notificacaoId|empty> <texto|__NONE__>: builds the JSON of a new dispute with proper escaping
cj() { python3 -c 'import sys,json
nid,t=sys.argv[1],sys.argv[2]
d={}
if nid: d["notificacaoId"]=int(nid)
if t != "__NONE__": d["texto"]=t
print(json.dumps(d))' "$1" "$2"; }
# jt <justificativa>: {"justificativa": ...}
jt() { python3 -c 'import sys,json; print(json.dumps({"justificativa": sys.argv[1]}))' "$1"; }
# submit <token> <notificacaoId> <texto> <outfile>: prints the status of POST /contestacoes
submit() { post_json "$1" /contestacoes "$(cj "$2" "$3")" "$4"; }
# nova <descricao>: admin registers a notification for unit 1 (Joao) dated today, prints the id
nova() {
  local body c
  body="{\"unidadeId\":1,\"tipoInfracaoId\":1,\"descricao\":\"$1\",\"dataOcorrencia\":\"$HOJE\"}"
  for _ in $(seq 1 15); do
    c=$(post_json "$ADMIN" /notificacoes "$body" build/smoke3-nova.json)
    [ "$c" != "503" ] && break
    sleep 2
  done
  [ "$c" = "201" ] && json id < build/smoke3-nova.json
}
# prazo_ok <notification json>: prazoLimite == America/Fortaleza date of dataRegistro + 5 days
prazo_ok() { python3 -c 'import sys,json,re
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo
d=json.loads(sys.argv[1])
s=d["dataRegistro"].replace("Z","+00:00")
s=re.sub(r"\.(\d{1,6})\d*", lambda m: "."+m.group(1).ljust(6,"0"), s)
ts=datetime.fromisoformat(s)
exp=(ts.astimezone(ZoneInfo("America/Fortaleza")).date()+timedelta(days=5)).isoformat()
sys.exit(0 if d["prazoLimite"]==exp else 1)' "$1"; }
msg_of() { json message < "$1" 2>/dev/null; }

HOJE=$(TZ=America/Fortaleza date +%F)
STAMP=$(date +%s)

echo "== Readiness =="
READY=0
for _ in $(seq 1 60); do
  ADMIN=$(token_of admin@multaja.com admin123)
  if [ -n "${ADMIN:-}" ] && [ "$(get_code "$ADMIN" /notificacoes)" = "200" ] \
     && [ "$(get_code "$ADMIN" /contestacoes/notificacao/101)" = "200" ]; then READY=1; break; fi
  sleep 2
done
check "stack ready: admin login, GET /api/notificacoes and GET /api/contestacoes/notificacao/101 -> 200 within 120 s" expect_eq "$READY" "1"
if [ "$READY" != "1" ]; then
  echo "SMOKE PHASE 3: 1 CHECK(S) FAILED"
  exit 1
fi
JOAO=$(token_of joao@multaja.com 123456)
MARIA=$(token_of maria@multaja.com 123456)
CARLOS=$(token_of carlos@multaja.com 123456)
check "all four logins returned a token" test -n "$ADMIN" -a -n "$JOAO" -a -n "$MARIA" -a -n "$CARLOS"

echo "== Seed =="
N102=$(get "$ADMIN" /notificacoes/102)
N103=$(get "$ADMIN" /notificacoes/103)
check "102 is ENCERRADA owned by Joao (2)" pyok "$N102" "d['status']=='ENCERRADA' and d['proprietarioId']==2"
check "103 is ENCERRADA owned by Maria (3)" pyok "$N103" "d['status']=='ENCERRADA' and d['proprietarioId']==3"
C102=$(get "$ADMIN" /contestacoes/notificacao/102)
C103=$(get "$ADMIN" /contestacoes/notificacao/103)
C101=$(get "$ADMIN" /contestacoes/notificacao/101)
check "dispute of 102 is ACEITA with a justification and dataAnalise" pyok "$C102" \
  "d['status']=='ACEITA' and bool(d['justificativa']) and bool(d['dataAnalise'])"
check "dispute of 103 is REJEITADA with a non-blank justification" pyok "$C103" \
  "d['status']=='REJEITADA' and bool((d['justificativa'] or '').strip())"
N101=$(get "$ADMIN" /notificacoes/101)
check "101 is CONTESTADA or ENCERRADA, and its dispute is AGUARDANDO_ANALISE exactly when 101 is CONTESTADA" \
  pyok2 "$N101" "$C101" "d['status'] in ('CONTESTADA','ENCERRADA') and (e['status']=='AGUARDANDO_ANALISE') == (d['status']=='CONTESTADA')"
N5=$(get "$MARIA" /notificacoes/5)
check "notification 5 (Maria) is PENDENTE, podeContestar false, PRAZO_ENCERRADO" pyok "$N5" \
  "d['status']=='PENDENTE' and d['podeContestar'] is False and d['motivoBloqueio']=='PRAZO_ENCERRADO'"
LISTA0=$(get "$ADMIN" /notificacoes)
check "admin list has PENDENTE and ENCERRADA rows" pyok "$LISTA0" \
  "{'PENDENTE','ENCERRADA'} <= {n['status'] for n in d}"

if [ "$FRESH" = "1" ]; then
  echo "== Seed strict (--fresh) =="
  check "101 is CONTESTADA, its dispute AGUARDANDO_ANALISE, read by Carlos (owner 4)" pyok2 \
    "$(get "$CARLOS" /notificacoes/101)" "$(get "$CARLOS" /contestacoes/notificacao/101)" \
    "d['status']=='CONTESTADA' and d['proprietarioId']==4 and e['status']=='AGUARDANDO_ANALISE' and e['proprietarioId']==4"
  for i in 1 2 3 4; do
    check "seeded $i is PENDENTE, podeContestar true, motivoBloqueio null" pyok "$(get "$ADMIN" "/notificacoes/$i")" \
      "d['status']=='PENDENTE' and d['podeContestar'] is True and d['motivoBloqueio'] is None"
  done
  check "admin list holds PENDENTE, CONTESTADA and ENCERRADA" pyok "$LISTA0" \
    "{'PENDENTE','CONTESTADA','ENCERRADA'} <= {n['status'] for n in d}"
  check "the three seeded disputes have exactly the statuses AGUARDANDO_ANALISE, ACEITA, REJEITADA" pyok2 \
    "$C101" "[$C102,$C103]" "sorted([d['status'], e[0]['status'], e[1]['status']]) == ['ACEITA','AGUARDANDO_ANALISE','REJEITADA']"
fi

echo "== SC1: owner disputes =="
N1=$(nova "Smoke fase 3 N1 $STAMP")
N2=$(nova "Smoke fase 3 N2 $STAMP")
check "admin registered two fresh notifications (N1, N2)" test -n "$N1" -a -n "$N2"
J_N1=$(get "$JOAO" "/notificacoes/$N1")
check "Joao GET N1: podeContestar true, motivoBloqueio null, PENDENTE" pyok "$J_N1" \
  "d['status']=='PENDENTE' and d['podeContestar'] is True and d['motivoBloqueio'] is None"
check "N1 prazoLimite is the Fortaleza date of dataRegistro plus 5 days" prazo_ok "$J_N1"
check "dispute read for N1 before submitting -> 404" expect_eq "$(get_code "$JOAO" "/contestacoes/notificacao/$N1")" "404"
for i in 1 2 3 4; do
  C=$(submit "$MARIA" 5 "Tentativa $i fora do prazo" build/smoke3-422.json)
  check "Maria submit on expired 5, attempt $i -> 422 with the deadline message" test "$C" = "422" \
    -a -n "$(msg_of build/smoke3-422.json | grep -E 'O prazo para contestar terminou em [0-9]{2}/[0-9]{2}/[0-9]{4}\.')"
done
TEXTO_IN=$'  Contestação de teste: não fui eu. Çé 🙂\nAtt.  '
C_OK=$(submit "$JOAO" "$N1" "$TEXTO_IN" build/smoke3-d1.json)
check "Joao submits N1 right after four 422s -> 201 (breaker still closed)" expect_eq "$C_OK" "201"
D1_BODY=$(cat build/smoke3-d1.json)
check "new dispute is AGUARDANDO_ANALISE with the trimmed text (accents, emoji, newline kept)" env TIN="$TEXTO_IN" python3 -c '
import sys,json,os
d=json.loads(sys.argv[1])
sys.exit(0 if d["status"]=="AGUARDANDO_ANALISE" and d["texto"]==os.environ["TIN"].strip() else 1)' "$D1_BODY"
J_N1B=$(get "$JOAO" "/notificacoes/$N1")
check "Joao GET N1 after the dispute: CONTESTADA, podeContestar false, JA_CONTESTADA, contestacaoEmAberto true" pyok "$J_N1B" \
  "d['status']=='CONTESTADA' and d['podeContestar'] is False and d['motivoBloqueio']=='JA_CONTESTADA' and d['contestacaoEmAberto'] is True"
check "second Joao submit on N1 -> 409" expect_eq "$(submit "$JOAO" "$N1" "De novo" build/smoke3-409.json)" "409"
check "Maria submitting N1 -> 404" expect_eq "$(submit "$MARIA" "$N1" "Nao e minha" /dev/null)" "404"
check "Maria submitting N2 -> 404" expect_eq "$(submit "$MARIA" "$N2" "Nao e minha" /dev/null)" "404"
check "Joao dispute read for N2 -> 404 and N2 is still PENDENTE (nothing left behind)" test \
  "$(get_code "$JOAO" "/contestacoes/notificacao/$N2")" = "404" -a "$(get "$JOAO" "/notificacoes/$N2" | json status)" = "PENDENTE"
check "Maria dispute read for 5 -> 404 (the 422s left no row)" expect_eq "$(get_code "$MARIA" /contestacoes/notificacao/5)" "404"
check "admin submit -> 403" expect_eq "$(submit "$ADMIN" "$N2" "Admin nao contesta" /dev/null)" "403"
check "no token on submit -> 401" expect_eq "$(submit "" "$N2" "Sem token" /dev/null)" "401"
check "Joao submit with blank text -> 400" expect_eq "$(submit "$JOAO" "$N2" "   " /dev/null)" "400"
X2001=$(python3 -c 'print("x"*2001)')
X2000=$(python3 -c 'print("x"*2000)')
check "Joao submit with 2001 characters -> 400" expect_eq "$(submit "$JOAO" "$N2" "$X2001" /dev/null)" "400"
check "Joao submit without notificacaoId -> 400" expect_eq "$(submit "$JOAO" "" "Sem id" /dev/null)" "400"
check "Joao submit with exactly 2000 characters -> 201" expect_eq "$(submit "$JOAO" "$N2" "$X2000" build/smoke3-d2.json)" "201"
D2=$(json id < build/smoke3-d2.json 2>/dev/null || echo 0)
check "N2 dispute has an id" test "$D2" -gt 0
check "admin POST /notificacoes/N1/contestar -> 403" expect_eq "$(code -X POST -H "Authorization: Bearer $ADMIN" "$API/notificacoes/$N1/contestar")" "403"
# /internal/** must be unreachable through the gateway itself (nginx on :3000 only proxies /api/, so it proves nothing).
# Hit the published gateway port directly. No route matches /internal/**, and Spring Cloud Gateway does not run its global
# filters (401/403) for an unrouted path, so the observed denial is a gateway 404. 401/403 would appear if a route or
# rule were ever added. Anything else (2xx, 3xx, 5xx, 000 = gateway unreachable) means the isolation is not proven.
GW="http://localhost:${GATEWAY_PORT:-8080}"
internal_denied() { case "$1" in 401|403|404) return 0 ;; *) return 1 ;; esac; }
INTERNAL_ADMIN=$(code -X POST -H "Authorization: Bearer $ADMIN" "$GW/internal/notificacoes/$N1/contestar")
check "gateway denies POST /internal/** for ADMIN (401/403/404, got $INTERNAL_ADMIN)" internal_denied "$INTERNAL_ADMIN"
INTERNAL_ANON=$(code -X POST "$GW/internal/notificacoes/$N1/contestar")
check "gateway denies POST /internal/** without a token (401/403/404, got $INTERNAL_ANON)" internal_denied "$INTERNAL_ANON"

echo "== SC2: admin analyzes =="
A_N1=$(get "$ADMIN" "/notificacoes/$N1")
check "admin GET N1 has the full notification fields and status CONTESTADA" pyok "$A_N1" \
  "all(k in d and d[k] for k in ('unidadeCodigo','tipoInfracaoNome','descricao','dataOcorrencia','dataRegistro')) and d['status']=='CONTESTADA'"
A_D1=$(get "$ADMIN" "/contestacoes/notificacao/$N1")
check "admin dispute read for N1 has texto, dataEnvio and AGUARDANDO_ANALISE" pyok "$A_D1" \
  "bool(d['texto']) and bool(d['dataEnvio']) and d['status']=='AGUARDANDO_ANALISE'"
D1=$(echo "$A_D1" | json id 2>/dev/null || echo 0)
check "N1 dispute has an id" test "$D1" -gt 0
check "reject D1 with {} -> 400" expect_eq "$(post_json "$ADMIN" "/contestacoes/$D1/rejeitar" '{}' /dev/null)" "400"
check "reject D1 with a blank justification -> 400" expect_eq "$(post_json "$ADMIN" "/contestacoes/$D1/rejeitar" "$(jt '   ')" /dev/null)" "400"
check "D1 is still AGUARDANDO_ANALISE after the rejected attempts" pyok "$(get "$ADMIN" "/contestacoes/notificacao/$N1")" \
  "d['status']=='AGUARDANDO_ANALISE'"
check "Joao reject -> 403" expect_eq "$(post_json "$JOAO" "/contestacoes/$D1/rejeitar" "$(jt 'Nao pode')" /dev/null)" "403"
check "Joao accept -> 403" expect_eq "$(post_empty "$JOAO" "/contestacoes/$D1/aceitar" /dev/null)" "403"
R_CODE=$(post_json "$ADMIN" "/contestacoes/$D1/rejeitar" "$(jt '  Câmeras confirmam o barulho.  ')" build/smoke3-rej.json)
check "admin rejects D1 with a justification -> 200 REJEITADA with the trimmed justification" test "$R_CODE" = "200" \
  -a "$(json status < build/smoke3-rej.json)" = "REJEITADA" -a "$(json justificativa < build/smoke3-rej.json)" = "Câmeras confirmam o barulho."
check "N1 is ENCERRADA, motivoBloqueio ENCERRADA, contestacaoEmAberto false" pyok "$(get "$ADMIN" "/notificacoes/$N1")" \
  "d['status']=='ENCERRADA' and d['motivoBloqueio']=='ENCERRADA' and d['contestacaoEmAberto'] is False"
check "accept D1 after the answer -> 409" expect_eq "$(post_empty "$ADMIN" "/contestacoes/$D1/aceitar" /dev/null)" "409"
R2=$(post_json "$ADMIN" "/contestacoes/$D1/rejeitar" "$(jt 'Segunda tentativa')" build/smoke3-rej2.json)
check "reject D1 again -> 409 'Esta contestação já foi analisada.'" test "$R2" = "409" \
  -a "$(msg_of build/smoke3-rej2.json)" = "Esta contestação já foi analisada."
A_CODE=$(post_empty "$ADMIN" "/contestacoes/$D2/aceitar" build/smoke3-acc.json)
check "admin accepts D2 with no body -> 200 ACEITA with justificativa null" test "$A_CODE" = "200" \
  -a "$(json status < build/smoke3-acc.json)" = "ACEITA" -a "$(json justificativa < build/smoke3-acc.json)" = "None"
check "N2 is ENCERRADA" pyok "$(get "$ADMIN" "/notificacoes/$N2")" "d['status']=='ENCERRADA'"
check "accept 999999 -> 404" expect_eq "$(post_empty "$ADMIN" /contestacoes/999999/aceitar /dev/null)" "404"
F_ENC=$(get "$ADMIN" "/notificacoes?status=ENCERRADA")
F_CONT=$(get "$ADMIN" "/notificacoes?status=CONTESTADA")
check "?status=ENCERRADA contains N1 and N2" pyok2 "$F_ENC" "[$N1,$N2]" "set(e) <= {n['id'] for n in d}"
check "?status=CONTESTADA contains neither N1 nor N2" pyok2 "$F_CONT" "[$N1,$N2]" "not (set(e) & {n['id'] for n in d})"

echo "== SC3: owner sees the result =="
check "Joao dispute read for N1 -> REJEITADA with the justification and dataAnalise" pyok "$(get "$JOAO" "/contestacoes/notificacao/$N1")" \
  "d['status']=='REJEITADA' and d['justificativa']=='Câmeras confirmam o barulho.' and bool(d['dataAnalise'])"
check "Joao dispute read for N2 -> ACEITA with justificativa null and dataAnalise" pyok "$(get "$JOAO" "/contestacoes/notificacao/$N2")" \
  "d['status']=='ACEITA' and d['justificativa'] is None and bool(d['dataAnalise'])"
M_N1_CODE=$(curl -s -o build/smoke3-m1.json -w '%{http_code}' -H "Authorization: Bearer $MARIA" "$API/contestacoes/notificacao/$N1")
curl -s -o build/smoke3-m2.json -H "Authorization: Bearer $MARIA" "$API/contestacoes/notificacao/999999"
check "Maria reading N1's dispute -> 404 with the same message as a missing id" test "$M_N1_CODE" = "404" \
  -a -n "$(msg_of build/smoke3-m1.json)" -a "$(msg_of build/smoke3-m1.json)" = "$(msg_of build/smoke3-m2.json)"
check "Carlos reading N1's dispute -> 404" expect_eq "$(get_code "$CARLOS" "/contestacoes/notificacao/$N1")" "404"

if [ "$RESILIENCE" = "1" ]; then
  echo "== SC4: resilience, notificacao-service down =="
  MSG_DOWN="Serviço de notificações indisponível, tente novamente."
  N3=$(nova "Smoke fase 3 N3 $STAMP")
  N4=$(nova "Smoke fase 3 N4 $STAMP")
  check "resilience: admin registered N3 and N4" test -n "$N3" -a -n "$N4"
  check "resilience: Joao disputes N4 before the outage -> 201" expect_eq "$(submit "$JOAO" "$N4" "Contestacao N4 $STAMP" build/smoke3-d4.json)" "201"
  D4=$(json id < build/smoke3-d4.json 2>/dev/null || echo 0)
  trap 'docker compose start notificacao-service >/dev/null 2>&1' EXIT
  docker compose stop notificacao-service >/dev/null 2>&1
  DOWN_CODE=000
  for _ in $(seq 1 20); do
    DOWN_CODE=$(submit "$JOAO" "$N3" "Contestacao N3 $STAMP" build/smoke3-down.json)
    [ "$DOWN_CODE" = "503" ] && break
    sleep 2
  done
  check "resilience: submit with notificacao-service down -> 503" expect_eq "$DOWN_CODE" "503"
  check "resilience: 503 message is '$MSG_DOWN'" expect_eq "$(msg_of build/smoke3-down.json)" "$MSG_DOWN"
  check "resilience: dispute read for N3 stays 404 (nothing half-written, reads need no remote call)" \
    expect_eq "$(get_code "$JOAO" "/contestacoes/notificacao/$N3")" "404"
  ANS_DOWN=$(post_empty "$ADMIN" "/contestacoes/$D4/aceitar" build/smoke3-ans-down.json)
  check "resilience: answering D4 with notificacao-service down -> 503 with the message" test "$ANS_DOWN" = "503" \
    -a "$(msg_of build/smoke3-ans-down.json)" = "$MSG_DOWN"
  check "resilience: D4 is still AGUARDANDO_ANALISE with dataAnalise null" pyok "$(get "$ADMIN" "/contestacoes/notificacao/$N4")" \
    "d['status']=='AGUARDANDO_ANALISE' and d['dataAnalise'] is None"
  docker compose start notificacao-service >/dev/null 2>&1
  HEALTH=""
  for _ in $(seq 1 60); do
    HEALTH=$(docker compose ps notificacao-service --format '{{.Health}}')
    [ "$HEALTH" = "healthy" ] && break
    sleep 2
  done
  check "resilience: notificacao-service healthy again within 120 s" expect_eq "$HEALTH" "healthy"
  UP_CODE=000
  for _ in $(seq 1 60); do
    UP_CODE=$(submit "$JOAO" "$N3" "Contestacao N3 $STAMP" build/smoke3-up.json)
    [ "$UP_CODE" = "201" ] && break
    sleep 2
  done
  check "resilience: the same submit recovers after the restart -> 201" expect_eq "$UP_CODE" "201"
  ANS_UP=000
  for _ in $(seq 1 60); do
    ANS_UP=$(post_empty "$ADMIN" "/contestacoes/$D4/aceitar" build/smoke3-ans-up.json)
    [ "$ANS_UP" = "200" ] && break
    sleep 2
  done
  check "resilience: the same answer recovers after the restart -> 200" expect_eq "$ANS_UP" "200"
  check "resilience: N4 reads ENCERRADA after the recovered answer" pyok "$(get "$ADMIN" "/notificacoes/$N4")" "d['status']=='ENCERRADA'"
fi

echo
if [ "$FAILS" -eq 0 ]; then
  echo "SMOKE PHASE 3: ALL CHECKS PASSED"
  exit 0
fi
echo "SMOKE PHASE 3: ${FAILS} CHECK(S) FAILED"
exit 1
