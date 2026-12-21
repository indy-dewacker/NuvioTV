#!/usr/bin/env bash
#
# Runs only the unit-test classes that match the changed files.
#
# Usage: scripts/changed-tests.sh [base-ref]     (default base: dev)
#   CHANGED_FILES="a.kt b.kt" scripts/changed-tests.sh   -> use this list instead of git
#   DRY_RUN=1 scripts/changed-tests.sh                   -> print the --tests filters, run nothing
#
# A changed file Foo.kt (main or test) selects test classes named Foo, FooTest, FooTests.
# Works from any worktree: it runs from the repo root of the current directory.
set -uo pipefail

cd "$(git rev-parse --show-toplevel)" || exit 1
BASE="${1:-dev}"

if [ -n "${CHANGED_FILES:-}" ]; then
  files="$(printf '%s\n' $CHANGED_FILES)"
else
  files="$( { git diff --name-only "$BASE"...HEAD 2>/dev/null; git diff --name-only HEAD; git ls-files --others --exclude-standard; } | sort -u)"
fi

filters=()
while IFS= read -r f; do
  case "$f" in
    app/src/main/java/*.kt|app/src/test/java/*.kt) ;;
    *) continue ;;
  esac
  name="$(basename "$f" .kt)"
  name="${name%Tests}"; name="${name%Test}"
  tests="$(find app/src/test/java -name "${name}.kt" -o -name "${name}Test.kt" -o -name "${name}Tests.kt" 2>/dev/null)"
  for t in $tests; do
    cls="$(basename "$t" .kt)"
    case " ${filters[*]:-} " in *" $cls "*) ;; *) filters+=("$cls") ;; esac
  done
done <<< "$files"

if [ "${#filters[@]}" -eq 0 ]; then
  echo "No matching unit tests for the changed files."
  exit 0
fi

args=()
for c in "${filters[@]}"; do args+=(--tests "*.$c"); done
echo "Test classes: ${filters[*]}"
[ -n "${DRY_RUN:-}" ] && { echo "./gradlew :app:testDebugUnitTest ${args[*]}"; exit 0; }
exec ./gradlew :app:testDebugUnitTest -Pkotlin.compiler.execution.strategy=in-process "${args[@]}"
