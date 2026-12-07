#!/usr/bin/env bash
# Publication gate: run before EVERY push to the public repository (https://github.com/CarlosRPL/multaja).
# Exit 1 means do NOT push. Read-only: no network, no writes.
# Usage: bash scripts/pre-push-check.sh && git push origin master
# Matches are reported by path:line only, never by value.
set -uo pipefail

cd "$(dirname "$0")/.."
FAILS=0
EXPECTED_ORIGIN="https://github.com/CarlosRPL/multaja.git"
PAT='(BEGIN [A-Z ]*PRIVATE KEY|ghp_[A-Za-z0-9]{20,}|gho_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AKIA[0-9A-Z]{16}|sk-[A-Za-z0-9]{20,}|xox[baprs]-[A-Za-z0-9-]{10,}|AIza[0-9A-Za-z_-]{30,}|eyJ[A-Za-z0-9_-]{15,}\.[A-Za-z0-9_-]{15,}\.)'

check() {
  local name="$1"; shift
  if "$@" >/dev/null; then echo "PASS: $name"; else echo "FAIL: $name"; FAILS=$((FAILS + 1)); fi
}

on_master() { [ "$(git rev-parse --abbrev-ref HEAD)" = "master" ]; }
tree_clean() { [ -z "$(git status --porcelain)" ]; }
no_secret_in_tree() {
  local hits
  hits=$(git grep -nIE "$PAT" -- . | cut -d: -f1,2)
  [ -z "$hits" ] || { echo "$hits" >&2; return 1; }
}
no_secret_in_history() {
  local hits
  # shellcheck disable=SC2046
  hits=$(git grep -nIE "$PAT" $(git rev-list master) -- . | cut -d: -f2,3 | sort -u)
  [ -z "$hits" ] || { echo "$hits" >&2; return 1; }
}
# Forbidden file types and env files. core.quotePath=false is essential: with git's default quoting a
# non-ASCII name is printed as "...\303\247....pdf" (trailing quote), and a "\.pdf$" test would silently miss it.
FORBIDDEN_RE='\.(pdf|docx|pem|key|p12|jks)$|(^|/)\.env(\.[^/]*)?$'
ENV_EXAMPLE_RE='(^|/)\.env\.example$'
filter_forbidden() { grep -iE "$FORBIDDEN_RE" | grep -ivE "$ENV_EXAMPLE_RE"; }
no_tracked_forbidden() {
  local hits
  hits=$(git -c core.quotePath=false ls-files | filter_forbidden)
  [ -z "$hits" ] || { echo "$hits" >&2; return 1; }
}
no_forbidden_in_history() {
  local hits
  hits=$(git -c core.quotePath=false log master --name-only --format= | filter_forbidden | sort -u)
  [ -z "$hits" ] || { echo "$hits" >&2; return 1; }
}
# Only these tracked paths may start with "." (any path component). This keeps local tool/planning
# directories out of the public repository without having to name them here.
DOT_ALLOWLIST='^(\.dockerignore|\.env\.example|\.gitignore|frontend/\.dockerignore)$'
only_allowlisted_dotpaths() {
  local hits
  hits=$(git -c core.quotePath=false ls-files | grep -E '(^|/)\.' | grep -vE "$DOT_ALLOWLIST")
  [ -z "$hits" ] || { echo "$hits" >&2; return 1; }
}
# Extra forbidden patterns (one ERE per line, '#' comments allowed) live in an UNTRACKED local file so the
# patterns themselves are never published. Only categories and file paths are printed, never the pattern.
LOCAL_FORBIDDEN="$(git rev-parse --git-path info/pre-push-forbidden)"
local_pats() { grep -vE '^[[:space:]]*(#|$)' "$LOCAL_FORBIDDEN"; }
no_local_forbidden() {
  local rc bad=0 hits
  # git/grep exit codes: 0 = match found (violation), 1 = no match (ok), >1 = error (treated as failure)
  git log master --format=%B | grep -iE -f <(local_pats) >/dev/null; rc=$?
  [ "$rc" -eq 1 ] || { echo "forbidden pattern found in master's commit messages (or invalid pattern file)" >&2; bad=1; }
  git log master --format='%an%n%ae%n%cn%n%ce' | grep -iE -f <(local_pats) >/dev/null; rc=$?
  [ "$rc" -eq 1 ] || { echo "forbidden pattern found in author/committer names or e-mails (or invalid pattern file)" >&2; bad=1; }
  git -c core.quotePath=false ls-files | grep -iE -f <(local_pats) >/dev/null; rc=$?
  [ "$rc" -eq 1 ] || { echo "forbidden pattern found in a tracked file path (or invalid pattern file)" >&2; bad=1; }
  hits=$(git -c core.quotePath=false grep -lIiE -f <(local_pats) -- . 2>/dev/null)
  [ -z "$hits" ] || { echo "forbidden pattern found in tracked file contents:" >&2; echo "$hits" >&2; bad=1; }
  [ "$bad" -eq 0 ]
}
ignored_samples() { git check-ignore -q ref.pdf && git check-ignore -q ref.docx && git check-ignore -q .env; }
no_trailer_or_ai_mention() {
  local msgs
  msgs=$(git log master --format=%B) || return 1
  ! printf '%s\n' "$msgs" | grep -qiE 'co-authored-by'
}
no_ai_email() {
  local mails
  mails=$(git log master --format='%ae%n%ce') || return 1
  ! printf '%s\n' "$mails" | grep -qi 'noreply@'
}
postman_placeholders() {
  python3 - <<'PY'
import json, sys
ALLOWED = {"{{adminToken}}", "{{joaoToken}}", "{{mariaToken}}", "token-invalido"}
d = json.load(open("postman/MultaJa.postman_collection.json"))
bad = []
def walk(o):
    if isinstance(o, dict):
        if o.get("type") == "bearer" and isinstance(o.get("bearer"), list):
            for e in o["bearer"]:
                if e.get("key") == "token" and e.get("value") not in ALLOWED:
                    bad.append("bearer value is not a placeholder")
        for v in o.values():
            walk(v)
    elif isinstance(o, list):
        for v in o:
            walk(v)
walk(d)
if bad:
    print("\n".join(bad), file=sys.stderr)
    sys.exit(1)
PY
}
remote_ok() {
  local remotes
  remotes=$(git remote)
  case "$remotes" in
    "") return 0 ;;
    origin) [ "$(git remote get-url origin)" = "$EXPECTED_ORIGIN" ] ;;
    *) return 1 ;;
  esac
}

check "current branch is master" on_master
check "working tree is clean" tree_clean
check "no secret-shaped string in the tracked tree" no_secret_in_tree
check "no secret-shaped string in master's history" no_secret_in_history
check "no pdf/docx/key/.env file tracked (.env.example is allowed)" no_tracked_forbidden
check "no pdf/docx/key/.env file ever committed on master" no_forbidden_in_history
check "only allowlisted tracked paths start with a dot" only_allowlisted_dotpaths
check ".gitignore ignores *.pdf, *.docx and .env" ignored_samples
check "no Co-Authored-By trailer in master's commit messages" no_trailer_or_ai_mention
check "no noreply author/committer e-mail on master" no_ai_email
if [ -f "$LOCAL_FORBIDDEN" ]; then
  check "no local forbidden pattern in history or tracked tree (patterns from untracked info/pre-push-forbidden)" no_local_forbidden
else
  echo "SKIP: local forbidden patterns (no untracked file at $LOCAL_FORBIDDEN)"
fi
check "Postman bearer values are placeholders" postman_placeholders
check "remote is absent or origin = $EXPECTED_ORIGIN" remote_ok

echo
if [ "$FAILS" -eq 0 ]; then
  echo "PRE-PUSH CHECK: ALL CHECKS PASSED"
  exit 0
fi
echo "PRE-PUSH CHECK: ${FAILS} CHECK(S) FAILED"
exit 1
