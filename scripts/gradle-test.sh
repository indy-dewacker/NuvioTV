#!/usr/bin/env bash
#
# Runs unit tests and reports what really ran.
#
# Usage: scripts/gradle-test.sh [filter]...      (no filter: the full suite)
#   scripts/gradle-test.sh '*StreamAutoPlaySelector*' '*.SomeOtherTest'
#   MIN_FREE_GB=6 WAIT_MINUTES=15                -> how much free memory to wait for, how long
#
# Each filter goes to Gradle as --tests. The full log is saved under build/gradle-test/. Exits with
# Gradle's exit code, or 1 when a filter matched no test: Gradle itself says nothing about that
# when another filter does match.
# Works from any worktree: it runs from the repo root of the current directory.
set -uo pipefail

die() { echo "gradle-test.sh: $*" >&2; exit 1; }

args=()
for f in "$@"; do
  case "$f" in
    -h|--help) sed -n '3,/^set /{/^set /d;s/^# \{0,1\}//;p;}' "$0"; exit 0 ;;
    ""|-*) die "not a test filter: '$f'" ;;
  esac
  args+=(--tests "$f")
done

cd "$(git rev-parse --show-toplevel)" || exit 1

is_jdk17() { grep -q '^JAVA_VERSION="17[."]' "$1/release" 2>/dev/null; }
if ! is_jdk17 "${JAVA_HOME:-}"; then
  JAVA_HOME="C:/Program Files/Java/jdk-17"
  is_jdk17 "$JAVA_HOME" || die "JDK 17 not found: set JAVA_HOME to it"
fi
export JAVA_HOME

PYTHON=""
for p in python3 python; do "$p" -c '' >/dev/null 2>&1 && { PYTHON="$p"; break; }; done
[ -n "$PYTHON" ] || die "python not found (it reads the test results)"

# Git Bash has only MemFree, which is Windows' available memory. Linux has MemAvailable too.
free_mb() { awk '/^MemFree:/{f=$2} /^MemAvailable:/{a=$2} END{printf "%d", (a ? a : f) / 1024}' /proc/meminfo; }
min_gb="${MIN_FREE_GB:-6}"
wait_minutes="${WAIT_MINUTES:-15}"
[[ "$min_gb" =~ ^[0-9]+$ && "$wait_minutes" =~ ^[0-9]+$ ]] || die "MIN_FREE_GB and WAIT_MINUTES must be whole numbers"
[ -r /proc/meminfo ] || die "cannot read free memory from /proc/meminfo"
deadline=$((SECONDS + wait_minutes * 60))
waiting=""
while free="$(free_mb)"; [ "$free" -lt $((min_gb * 1024)) ]; do
  [ "$SECONDS" -lt "$deadline" ] || die "only $free MB memory free after $wait_minutes minutes, need $min_gb GB. No tests ran."
  [ -n "$waiting" ] || echo "Waiting for $min_gb GB free memory ($free MB now, at most $wait_minutes minutes)"
  waiting=1
  sleep 10
done

mkdir -p build/gradle-test || exit 1
log="build/gradle-test/$(date +%Y%m%d-%H%M%S)-$$.log"
marker="$log.start"
echo "Log: $(cygpath -am "$log" 2>/dev/null || echo "$PWD/$log")"
: > "$marker" || exit 1

# --rerun: without it an up-to-date test task runs nothing and leaves only older results.
./gradlew :app:testDebugUnitTest --rerun -Pkotlin.compiler.execution.strategy=in-process \
  --no-build-cache --console=plain ${args[@]+"${args[@]}"} > "$log" 2>&1 </dev/null
gradle_rc=$?

"$PYTHON" - "$marker" "$log" "$@" <<'PY'
import glob, os, re, sys
import xml.etree.ElementTree as ET

sys.stdout.reconfigure(encoding="utf-8", newline="\n")
marker, log, filters = sys.argv[1], sys.argv[2], sys.argv[3:]
started = os.stat(marker).st_mtime_ns

cases, failed, skipped = [], [], 0
for path in glob.glob("app/build/test-results/testDebugUnitTest/TEST-*.xml"):
    if os.stat(path).st_mtime_ns < started:
        continue  # left over from an earlier run
    for case in ET.parse(path).getroot().iter("testcase"):
        cls, name = case.get("classname", ""), case.get("name", "")
        cases.append((cls, name))
        skipped += case.find("skipped") is not None
        problem = case.find("failure")
        if problem is None:
            problem = case.find("error")
        if problem is not None:
            message = (problem.get("message") or problem.text or "").strip().splitlines()
            failed.append((cls, name, message[0][:300] if message else ""))

text = open(log, encoding="utf-8", errors="replace").read()
if not cases and "No tests found for given includes" not in text:
    print("No tests ran: the build stopped before them. See the log.")
    for line in [l for l in text.splitlines() if l.startswith("e: ") or re.match(r"> Task .* FAILED", l)][:20]:
        print("  " + line)
    sys.exit(1)

print("Tests: %d run, %d passed, %d failed, %d skipped" % (
    len(cases) - skipped, len(cases) - skipped - len(failed), len(failed), skipped))
for cls, name, message in sorted(failed):
    print("FAILED %s > %s\n       %s" % (cls, name, message))

# The same rules as Gradle's --tests: * is any text, a filter that starts with a capital is matched
# without the package, and a filter names a class or a class.method.
def matches(pattern, cls, name):
    regex = re.compile(".*".join(re.escape(part) for part in pattern.split("*")), re.S)
    if pattern[0].isupper():
        cls = cls.rsplit(".", 1)[-1]
    plain = re.sub(r"\[.*\]$", "", name)  # parameterized: test[0]
    return any(regex.fullmatch(s) for s in (cls, cls + "." + name, cls + "." + plain))

unmatched = [f for f in filters if not any(matches(f, c, n) for c, n in cases)]
for f in unmatched:
    print("NO MATCH: filter '%s' matched no test" % f)
sys.exit(1 if unmatched else 0)
PY
report_rc=$?
rm -f "$marker"

echo "Gradle exit code: $gradle_rc"
[ "$gradle_rc" -ne 0 ] && exit "$gradle_rc"
exit "$report_rc"
