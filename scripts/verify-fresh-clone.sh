#!/usr/bin/env bash
# Verifies ROADMAP Phase 4 success criterion 5 and the professor path on a CLEAN clone from GitHub:
# the repository (without the gitignored reference docs) builds and runs with `docker compose up --build`.
# Usage: bash scripts/verify-fresh-clone.sh [--rapido] [repo-url]
#   default url: https://github.com/CarlosRPL/multaja.git
#   --rapido  clone + hygiene checks + `docker compose config` + `./gradlew build -x test`. Touches no container.
#   (full)    also runs `./gradlew build` with all tests (ITs not skipped), stops YOUR dev stack (containers stopped,
#             volumes kept), starts the clone as the throwaway Compose project multaja-fresh-clone with `up --build`,
#             runs the clone's own grading scripts (smoke-phase1, smoke-phase3 --fresh, smoke-phase4, run-postman,
#             demo-resiliencia), then removes ONLY that project and restarts the dev stack, even on failure.
# GATEWAY_PORT: an exported value wins, then GATEWAY_PORT in the repo .env, then 8080 (same value for dev and the clone).
# The dev stack is always addressed with an explicit -p <DEV_PROJECT> (COMPOSE_PROJECT_NAME or "multaja").
# Logs go to build/fresh-clone-*.log.
# Never pushes anything. Final line: FRESH CLONE: ALL CHECKS PASSED
set -uo pipefail

REPO="$(cd "$(dirname "$0")/.." && pwd)"
LOGS="$REPO/build"
PROJECT=multaja-fresh-clone
# The dev project is whatever the user's environment selects; it is captured once and used for every dev action.
DEV_PROJECT="${COMPOSE_PROJECT_NAME:-multaja}"
if [ -z "$PROJECT" ] || [ "$PROJECT" = "$DEV_PROJECT" ]; then
  echo "FATAL: refusing to run: the throwaway project must differ from the dev project ($DEV_PROJECT)" >&2
  exit 2
fi
# Respect an existing GATEWAY_PORT (environment first, then the repo .env); Compose gives the shell precedence over .env.
if [ -z "${GATEWAY_PORT:-}" ] && [ -f "$REPO/.env" ]; then
  GATEWAY_PORT=$(sed -n 's/^[[:space:]]*GATEWAY_PORT=//p' "$REPO/.env" | tail -n 1 | tr -d "\"' \r")
fi
: "${GATEWAY_PORT:=8080}"
export GATEWAY_PORT
unset COMPOSE_PROJECT_NAME

RAPIDO=0
URL="https://github.com/CarlosRPL/multaja.git"
DEFAULT_URL=1
for arg in "$@"; do
  case "$arg" in
    --rapido) RAPIDO=1 ;;
    *) URL="$arg"; DEFAULT_URL=0 ;;
  esac
done

FAILS=0
mkdir -p "$LOGS"
TMP=$(mktemp -d)
CLONE="$TMP/multaja"

check() {
  local name="$1"; shift
  if "$@" >/dev/null 2>&1; then echo "PASS: $name"; else echo "FAIL: $name"; FAILS=$((FAILS + 1)); fi
}
expect_eq() { [ "$1" = "$2" ]; }
dev_dc() { (cd "$REPO" && docker compose -p "$DEV_PROJECT" "$@"); }
dq() { (cd "$REPO" && docker compose -p "$DEV_PROJECT" exec -T "$1-db" psql -U "$1" -d "$1" -tAc "$2" 2>/dev/null | tr -d '[:space:]'); }
dev_counts() { echo "$(dq notificacao 'select count(*) from notificacao')/$(dq contestacao 'select count(*) from contestacao')/$(dq usuario 'select count(*) from usuario')"; }

DEV_BEFORE=""
cleanup() {
  local rc=$?
  trap - EXIT
  if [ "$RAPIDO" -eq 1 ]; then
    rm -rf "$TMP"
    exit "$rc"
  fi
  echo "== Cleanup: removing $PROJECT and restarting the dev stack =="
  if [ -d "$CLONE" ]; then
    (cd "$CLONE" && { docker compose -p "$PROJECT" down -v --rmi local >/dev/null 2>&1 || docker compose -p "$PROJECT" down -v >/dev/null 2>&1; })
  fi
  rm -rf "$TMP"
  unset COMPOSE_PROJECT_NAME
  if dev_dc up -d --wait --wait-timeout 300 >/dev/null 2>&1; then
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

if [ "$RAPIDO" -eq 1 ]; then
  trap 'rm -rf "$TMP"' EXIT
fi

echo "== Clone $URL =="
if git clone --quiet "$URL" "$CLONE" >"$LOGS/fresh-clone-git.log" 2>&1; then
  echo "PASS: git clone"
else
  echo "FAIL: git clone (see build/fresh-clone-git.log)"
  echo "FRESH CLONE: $((FAILS + 1)) CHECK(S) FAILED"
  rm -rf "$TMP"
  exit 1
fi

if [ "$DEFAULT_URL" -eq 1 ]; then
  CLONE_HEAD=$(git -C "$CLONE" rev-parse HEAD)
  LOCAL_MASTER=$(git -C "$REPO" rev-parse master)
  if [ "$CLONE_HEAD" = "$LOCAL_MASTER" ]; then
    echo "PASS: clone HEAD equals local master (${CLONE_HEAD:0:7})"
  else
    echo "FAIL: clone HEAD ${CLONE_HEAD:0:7} differs from local master ${LOCAL_MASTER:0:7} (push pending?)"
    FAILS=$((FAILS + 1))
  fi
fi

echo "== Hygiene of the clone =="
check "no *.pdf, *.docx or .env in the clone" test -z "$(find "$CLONE" -path "$CLONE/.git" -prune -o \( -name '*.pdf' -o -name '*.docx' -o -name '.env' \) -print)"
MODES=$(git -C "$CLONE" ls-files -s gradlew scripts | awk '{print $1}' | sort -u | tr '\n' ' ')
check "gradlew and every scripts/ file are executable (100755)" expect_eq "$MODES" "100755 "
check "docker compose config is valid in the clone" bash -c "cd '$CLONE' && docker compose config -q"

echo "== Build =="
if [ "$RAPIDO" -eq 1 ]; then
  if (cd "$CLONE" && ./gradlew build -x test --no-daemon) >"$LOGS/fresh-clone-gradle.log" 2>&1; then
    echo "PASS: ./gradlew build -x test in the clone"
  else
    echo "FAIL: ./gradlew build -x test in the clone (see build/fresh-clone-gradle.log)"
    FAILS=$((FAILS + 1))
  fi
  echo
  if [ "$FAILS" -eq 0 ]; then echo "FRESH CLONE: ALL CHECKS PASSED"; exit 0; fi
  echo "FRESH CLONE: ${FAILS} CHECK(S) FAILED"
  exit 1
fi

if (cd "$CLONE" && ./gradlew build --no-daemon --no-build-cache) >"$LOGS/fresh-clone-gradle.log" 2>&1; then
  echo "PASS: ./gradlew build (with tests) in the clone"
else
  echo "FAIL: ./gradlew build (with tests) in the clone (see build/fresh-clone-gradle.log)"
  FAILS=$((FAILS + 1))
fi
IT_REPORT=$(python3 - "$CLONE" <<'PY'
import glob, sys, xml.etree.ElementTree as ET
files = glob.glob(sys.argv[1] + "/**/TEST-*IT.xml", recursive=True)
if not files:
    print("no IT reports"); sys.exit(1)
bad = []
for f in files:
    r = ET.parse(f).getroot()
    if int(r.get("skipped", 0)) or int(r.get("failures", 0)) or int(r.get("errors", 0)):
        bad.append(f.split("/")[-1])
print(len(files), "IT classes", ("BAD: " + ",".join(bad)) if bad else "all ran")
sys.exit(1 if bad else 0)
PY
)
IT_RC=$?
check "integration tests ran in the clone with 0 skipped and 0 failures ($IT_REPORT)" test "$IT_RC" -eq 0

echo "== Throwaway project $PROJECT (dev stack stopped, volumes kept) =="
DEV_BEFORE=$(dev_counts)
trap cleanup EXIT
check "dev row counts were readable before stopping ($DEV_BEFORE)" test -n "$DEV_BEFORE" -a "$DEV_BEFORE" != "//"
dev_dc stop >/dev/null 2>&1
if (cd "$CLONE" && docker compose -p "$PROJECT" up --build -d --wait --wait-timeout 420) >"$LOGS/fresh-clone-up.log" 2>&1; then
  echo "PASS: $PROJECT started healthy from the clone with up --build"
else
  echo "FAIL: $PROJECT did not become healthy (see build/fresh-clone-up.log)"
  echo "FRESH CLONE: $((FAILS + 1)) CHECK(S) FAILED"
  exit 1
fi

echo "== The clone's own grading scripts =="
export COMPOSE_PROJECT_NAME="$PROJECT"
run_script() {
  local name="$1" final="$2"; shift 2
  (cd "$CLONE" && bash "scripts/$name.sh" "$@") >"$LOGS/fresh-clone-$name.log" 2>&1
  check "$name.sh $* ends with: $final" grep -q "$final" "$LOGS/fresh-clone-$name.log"
}
run_script smoke-phase1 'SMOKE PHASE 1: ALL CHECKS PASSED'
run_script smoke-phase3 'SMOKE PHASE 3: ALL CHECKS PASSED' --fresh
run_script smoke-phase4 'SMOKE PHASE 4: ALL CHECKS PASSED'
run_script run-postman 'POSTMAN: ALL REQUESTS PASSED'
run_script demo-resiliencia 'DEMO RESILIENCIA: CONCLUIDA'
unset COMPOSE_PROJECT_NAME

echo
if [ "$FAILS" -eq 0 ]; then
  echo "FRESH CLONE: ALL CHECKS PASSED"
  exit 0
fi
echo "FRESH CLONE: ${FAILS} CHECK(S) FAILED"
exit 1
