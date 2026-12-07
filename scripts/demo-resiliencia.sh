#!/usr/bin/env bash
# Guided resilience demo (ARQ-04 / Aula 04, Resilience4j circuit breaker).
# Usage: bash scripts/demo-resiliencia.sh [--pausar]      (GATEWAY_PORT honored, default 8080)
#   --pausar  when stdin is a terminal, waits for Enter before each step.
# What it shows: notificacao-service goes down, a dispute submitted through the gateway answers 503 with a friendly
# message (fail closed, nothing half-written), the breaker 'notificacao' of contestacao-service opens, the service
# comes back, the same call succeeds again and the admin can answer the dispute.
# It acts on the Compose project of the current directory (export COMPOSE_PROJECT_NAME to target a stack started
# with -p), creates one notification and one dispute for Joao (unit 1) per run, and ALWAYS restarts
# notificacao-service, even when a step fails (EXIT trap). Needs curl and python3. Every call goes through the
# gateway; the breaker state is read from inside the Compose network (docker compose exec), no port is published.
# Tokens stay in shell variables and are never printed.
set -uo pipefail

cd "$(dirname "$0")/.."
GW="http://localhost:${GATEWAY_PORT:-8080}"
API="$GW/api"
MSG_DOWN="Serviço de notificações indisponível, tente novamente."
PAUSAR=0
for arg in "$@"; do
  case "$arg" in
    --pausar) PAUSAR=1 ;;
    *) echo "uso: bash scripts/demo-resiliencia.sh [--pausar]" >&2; exit 2 ;;
  esac
done
mkdir -p build
OUT=build/demo-resiliencia

json() { python3 -c 'import sys,json
d=json.load(sys.stdin)
for k in sys.argv[1].split("."): d=d[k]
print(d)' "$1"; }
token_of() {
  curl -s -X POST -H 'Content-Type: application/json' -d "{\"email\":\"$1\",\"senha\":\"$2\"}" "$API/auth/login" | json token 2>/dev/null
}
passo() {
  echo
  echo "PASSO $1: $2"
  if [ "$PAUSAR" = "1" ] && [ -t 0 ]; then read -r -p "  (Enter para continuar) " _; fi
}
saude() { docker compose ps "$1" --format '{{.Health}}' 2>/dev/null; }
esperar_saudavel() {
  local h=""
  for _ in $(seq 1 60); do
    h=$(saude "$1")
    [ "$h" = "healthy" ] && return 0
    sleep 2
  done
  return 1
}

# estado_cb: prints one line and stores STATE (CLOSED | OPEN | HALF_OPEN) in ESTADO
ESTADO="?"
estado_cb() {
  local raw
  raw=$(docker compose exec -T contestacao-service curl -s http://127.0.0.1:8083/actuator/circuitbreakers 2>/dev/null)
  local line
  line=$(printf '%s' "$raw" | python3 -c 'import sys,json
try:
    b=json.load(sys.stdin)["circuitBreakers"]["notificacao"]
    print(b["state"], b.get("failedCalls", 0), b.get("notPermittedCalls", 0))
except Exception:
    print("DESCONHECIDO 0 0")')
  set -- $line
  ESTADO="$1"
  echo "ESTADO DO CIRCUIT BREAKER (notificacao): $1 (falhas: $2, chamadas barradas: $3)"
}

# submit: João disputes the demo notification; prints nothing, sets SUB_CODE and SUB_MSG
SUB_CODE=000
SUB_MSG=""
submit() {
  SUB_CODE=$(curl -s -o "$OUT-submit.json" -w '%{http_code}' -X POST -H "Authorization: Bearer $JOAO" \
    -H 'Content-Type: application/json' \
    -d "{\"notificacaoId\":$NOTIF,\"texto\":\"Demonstracao de resiliencia $STAMP\"}" "$API/contestacoes")
  SUB_MSG=$(json message < "$OUT-submit.json" 2>/dev/null || true)
}

STAMP=$(date +%s)
ONTEM=$(python3 -c 'from datetime import datetime, timedelta; from zoneinfo import ZoneInfo
print((datetime.now(ZoneInfo("America/Fortaleza")).date() - timedelta(days=1)).isoformat())')
FALHA=""
GOT_503_MSG=0
GOT_OPEN=0
GOT_201=0
GOT_200=0

echo "=== Demonstração de resiliência do MultaJá (circuit breaker) ==="

passo 0 "verificar se a stack está pronta (login, API e serviços saudáveis)"
READY=0
ADMIN=""
for _ in $(seq 1 60); do
  ADMIN=$(token_of admin@multaja.com admin123)
  if [ -n "$ADMIN" ] \
     && [ "$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $ADMIN" "$API/notificacoes")" = "200" ] \
     && [ "$(saude notificacao-service)" = "healthy" ] && [ "$(saude contestacao-service)" = "healthy" ]; then
    READY=1; break
  fi
  sleep 2
done
if [ "$READY" != "1" ]; then
  echo "DEMO RESILIENCIA: FALHOU (stack não está pronta)"
  exit 1
fi
JOAO=$(token_of joao@multaja.com 123456)
echo "Stack pronta."

passo 1 "o administrador registra uma notificação nova para o Apto 101 (João)"
NOTIF=""
for _ in $(seq 1 15); do
  C=$(curl -s -o "$OUT-nova.json" -w '%{http_code}' -X POST -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' \
    -d "{\"unidadeId\":1,\"tipoInfracaoId\":1,\"descricao\":\"Demonstracao de resiliencia $STAMP\",\"dataOcorrencia\":\"$ONTEM\"}" "$API/notificacoes")
  [ "$C" != "503" ] && break
  sleep 2
done
if [ "$C" = "201" ]; then NOTIF=$(json id < "$OUT-nova.json"); fi
if [ -z "$NOTIF" ] || [ -z "$JOAO" ]; then
  echo "DEMO RESILIENCIA: FALHOU (não foi possível registrar a notificação de demonstração)"
  exit 1
fi
echo "Notificação $NOTIF registrada (status HTTP $C)."

passo 2 "estado do circuit breaker antes da queda (esperado: CLOSED)"
estado_cb

passo 3 "derrubar o notificacao-service (um trap garante que ele volta ao final, mesmo se algo falhar)"
trap 'docker compose start notificacao-service >/dev/null 2>&1' EXIT
docker compose stop notificacao-service >/dev/null 2>&1
echo "notificacao-service parado."

passo 4 "João contesta a notificação $NOTIF com o serviço fora do ar"
SUB_CODE=000
for i in $(seq 1 20); do
  submit
  echo "  tentativa $i: HTTP $SUB_CODE ${SUB_MSG:+- $SUB_MSG}"
  [ "$SUB_CODE" = "503" ] && break
  sleep 2
done
[ "$SUB_CODE" = "503" ] && [ "$SUB_MSG" = "$MSG_DOWN" ] && GOT_503_MSG=1
echo "  mais 5 chamadas para o breaker acumular falhas e abrir:"
for i in 1 2 3 4 5; do
  submit
  echo "  chamada extra $i: HTTP $SUB_CODE ${SUB_MSG:+- $SUB_MSG}"
  [ "$SUB_CODE" = "503" ] && [ "$SUB_MSG" = "$MSG_DOWN" ] && GOT_503_MSG=1
done

passo 5 "estado do circuit breaker durante a queda (esperado: OPEN)"
estado_cb
[ "$ESTADO" = "OPEN" ] && GOT_OPEN=1

passo 6 "religar o notificacao-service e esperar ele ficar saudável"
docker compose start notificacao-service >/dev/null 2>&1
if esperar_saudavel notificacao-service; then
  echo "notificacao-service saudável novamente."
else
  echo "notificacao-service não ficou saudável em 120 s."
  FALHA="notificacao-service não voltou a ficar saudável"
fi

passo 7 "repetir a mesma contestação até funcionar (Eureka precisa registrar o serviço e o breaker espera 10 s aberto)"
SUB_CODE=000
for i in $(seq 1 60); do
  submit
  [ "$SUB_CODE" = "201" ] && break
  sleep 2
done
echo "  HTTP $SUB_CODE após $i tentativa(s)."
if [ "$SUB_CODE" = "201" ]; then
  GOT_201=1
  DISPUTA=$(json id < "$OUT-submit.json" 2>/dev/null || echo 0)
fi
estado_cb

passo 8 "o administrador aceita a contestação (segunda chamada ao notificacao-service, fecha a janela half-open)"
if [ "$GOT_201" = "1" ]; then
  A=000
  for i in $(seq 1 30); do
    A=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H "Authorization: Bearer $ADMIN" "$API/contestacoes/$DISPUTA/aceitar")
    [ "$A" = "200" ] && break
    sleep 2
  done
  echo "  HTTP $A após $i tentativa(s)."
  [ "$A" = "200" ] && GOT_200=1
else
  echo "  pulado: a contestação não foi criada."
fi
echo "  Estado final do breaker (CLOSED esperado; HALF_OPEN é possível e indica que a janela de teste ainda não completou):"
estado_cb

echo
[ "$GOT_503_MSG" = "1" ] || FALHA="${FALHA:-nenhum 503 com a mensagem esperada}"
[ "$GOT_OPEN" = "1" ] || FALHA="${FALHA:-breaker não ficou OPEN}"
[ "$GOT_201" = "1" ] || FALHA="${FALHA:-contestação não se recuperou (201)}"
[ "$GOT_200" = "1" ] || FALHA="${FALHA:-aceite não se recuperou (200)}"
if [ -z "$FALHA" ]; then
  echo "DEMO RESILIENCIA: CONCLUIDA"
  exit 0
fi
echo "DEMO RESILIENCIA: FALHOU ($FALHA)"
exit 1
