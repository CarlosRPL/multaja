#!/usr/bin/env bash
# Verifies ROADMAP Phase 3 success criterion 5: a start from EMPTY volumes seeds every notification and dispute status,
# and each service reads only its own database (one database per service).
# It runs on a THROWAWAY Compose project (multaja-fresh), so the dev volumes, which hold Phase 2 UAT data, are never reset.
# Flow: stop the dev stack (containers stopped, volumes kept) -> start -p multaja-fresh from empty volumes -> check ->
# remove ONLY the multaja-fresh project -> start the dev stack again. An EXIT trap does the last two steps even when
# a check fails, and compares the dev row counts before and after.
# Usage: bash scripts/verify-fresh-seed.sh        (GATEWAY_PORT defaults to 8080, same value for dev and fresh)
# Runs smoke-phase3.sh --fresh first and smoke-phase2.sh second on the fresh project, so strict seed assertions see untouched rows.
set -uo pipefail

cd "$(dirname "$0")/.."
PROJECT=multaja-fresh
if [ -z "$PROJECT" ] || [ "$PROJECT" = "multaja" ]; then
  echo "FATAL: refusing to run: PROJECT must be the throwaway project, never the dev project" >&2
  exit 2
fi
export GATEWAY_PORT="${GATEWAY_PORT:-8080}"
FAILS=0
mkdir -p build

check() {
  local name="$1"; shift
  if "$@" >/dev/null 2>&1; then echo "PASS: $name"; else echo "FAIL: $name"; FAILS=$((FAILS + 1)); fi
}
expect_eq() { [ "$1" = "$2" ]; }
# q <project-args...> is avoided: dev queries use plain `docker compose`, fresh queries use -p "$PROJECT".
fq() { docker compose -p "$PROJECT" exec -T "$1-db" psql -U "$1" -d "$1" -tAc "$2" 2>/dev/null | tr -d '[:space:]'; }
dq() { docker compose exec -T "$1-db" psql -U "$1" -d "$1" -tAc "$2" 2>/dev/null | tr -d '[:space:]'; }
dev_counts() { echo "$(dq notificacao 'select count(*) from notificacao')/$(dq contestacao 'select count(*) from contestacao')/$(dq usuario 'select count(*) from usuario')"; }

DEV_BEFORE=$(dev_counts)

cleanup() {
  local rc=$?
  trap - EXIT
  echo "== Cleanup: removing $PROJECT and restarting the dev stack =="
  docker compose -p "$PROJECT" down -v --rmi local >/dev/null 2>&1 || docker compose -p "$PROJECT" down -v >/dev/null 2>&1
  if docker compose up -d --wait --wait-timeout 300 >/dev/null 2>&1; then
    local after
    after=$(dev_counts)
    if [ -n "$DEV_BEFORE" ] && [ "$DEV_BEFORE" = "$after" ]; then
      echo "DEV DATA: row counts unchanged ($after = notificacao/contestacao/usuario)"
    else
      echo "FAIL: dev row counts changed or unreadable (before=$DEV_BEFORE after=$after)"
      rc=1
    fi
  else
    echo "FAIL: dev stack did not become healthy again"
    rc=1
  fi
  exit "$rc"
}
trap cleanup EXIT

echo "== Start: dev stack stopped (volumes kept), $PROJECT from empty volumes =="
check "dev row counts were readable before stopping ($DEV_BEFORE)" test -n "$DEV_BEFORE" -a "$DEV_BEFORE" != "//"
docker compose stop >/dev/null 2>&1
if docker compose -p "$PROJECT" up --build -d --wait --wait-timeout 420 >build/verify-fresh-up.log 2>&1; then
  echo "PASS: $PROJECT started healthy from empty volumes"
else
  echo "FAIL: $PROJECT did not become healthy (see build/verify-fresh-up.log)"
  echo "FRESH SEED: $((FAILS + 1)) CHECK(S) FAILED"
  exit 1
fi

echo "== Seed (SQL, before any smoke script creates rows) =="
check "Flyway: notificacao is at version 4" expect_eq "$(fq notificacao 'select max(version::int) from flyway_schema_history where success')" "4"
check "Flyway: contestacao is at version 3" expect_eq "$(fq contestacao 'select max(version::int) from flyway_schema_history where success')" "3"
check "Flyway: usuario is at version 2" expect_eq "$(fq usuario 'select max(version::int) from flyway_schema_history where success')" "2"
STATUS_SQL="select string_agg(status||':'||n, ',' order by status) from (select status, count(*) n from %s group by status) s"
check "notificacao statuses are CONTESTADA:1,ENCERRADA:2,PENDENTE:5" \
  expect_eq "$(fq notificacao "$(printf "$STATUS_SQL" notificacao)")" "CONTESTADA:1,ENCERRADA:2,PENDENTE:5"
check "contestacao statuses are ACEITA:1,AGUARDANDO_ANALISE:1,REJEITADA:1" \
  expect_eq "$(fq contestacao "$(printf "$STATUS_SQL" contestacao)")" "ACEITA:1,AGUARDANDO_ANALISE:1,REJEITADA:1"
check "exactly one PENDENTE notification is past the 5-day deadline" expect_eq \
  "$(fq notificacao "select count(*) from notificacao where status='PENDENTE' and (data_registro at time zone 'America/Fortaleza')::date + 5 < (now() at time zone 'America/Fortaleza')::date")" "1"

echo "== One database per service =="
check "notificacao-db has no contestacao table" expect_eq "$(fq notificacao "select to_regclass('public.contestacao') is null")" "t"
check "notificacao-db has no usuario table" expect_eq "$(fq notificacao "select to_regclass('public.usuario') is null")" "t"
check "contestacao-db has no notificacao table" expect_eq "$(fq contestacao "select to_regclass('public.notificacao') is null")" "t"
check "contestacao-db has no usuario table" expect_eq "$(fq contestacao "select to_regclass('public.usuario') is null")" "t"
check "usuario-db has no notificacao table" expect_eq "$(fq usuario "select to_regclass('public.notificacao') is null")" "t"
check "usuario-db has no contestacao table" expect_eq "$(fq usuario "select to_regclass('public.contestacao') is null")" "t"
for svc in usuario notificacao contestacao; do
  URLS=$(grep -h 'datasource.url' "microservices/$svc-service/src/main/resources/application-docker.yml")
  check "$svc-service application-docker.yml points only at $svc-db" test "$(echo "$URLS" | grep -c "//$svc-db:5432/$svc")" = "1" -a "$(echo "$URLS" | grep -c 'jdbc:')" = "1"
done

echo "== Smoke scripts on the fresh project =="
bash scripts/smoke-phase3.sh --fresh > build/smoke-phase3-fresh.log 2>&1
check "smoke-phase3.sh --fresh passes on empty volumes" grep -q 'SMOKE PHASE 3: ALL CHECKS PASSED' build/smoke-phase3-fresh.log
bash scripts/smoke-phase2.sh > build/smoke-phase2-fresh.log 2>&1
check "smoke-phase2.sh passes on empty volumes" grep -q 'SMOKE PHASE 2: ALL CHECKS PASSED' build/smoke-phase2-fresh.log

echo
if [ "$FAILS" -eq 0 ]; then
  echo "FRESH SEED: ALL CHECKS PASSED"
  exit 0
fi
echo "FRESH SEED: ${FAILS} CHECK(S) FAILED"
exit 1
