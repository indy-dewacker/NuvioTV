#!/usr/bin/env bash
#
# Looks at and drives the Android TV emulator. Never a real device: it only accepts an
# emulator-<port> serial, and it has no subcommand that installs, clears or uninstalls.
#
# Usage: scripts/emulator.sh [-s emulator-5554] <command>
#   screenshot [file]                 save a PNG, print its path
#   text                              all visible text, one item per line
#   focused                           the focused node: its text, class and bounds
#   move <up|down|left|right> <text> [max]
#                                     press that D-pad key until the focused node contains <text>
#                                     (at most <max> presses, default 20)
#   select <text>                     press select, only when the focused node contains <text>
#   link <uri> [package]              open a link in the app
#   recents [package]                 kill the app in the background, then reopen its task as
#                                     Recents does (restores saved state)
#
# <text> is case-sensitive and may be a part of the node's text.
# The package defaults to be.ondie.nuvioanime.debug.
# The serial is -s, else ANDROID_SERIAL, else emulator-5554. adb comes from PATH, ANDROID_HOME,
# ANDROID_SDK_ROOT or sdk.dir in local.properties.
set -uo pipefail

die() { echo "emulator.sh: $*" >&2; exit 1; }
usage() { sed -n '3,/^set /{/^set /d;s/^# \{0,1\}//;p;}' "$0"; }

check_serial() {
  [[ "$1" =~ ^emulator-[0-9]+$ ]] || die "refusing serial '$1' from $2: only emulator-<port> is allowed"
}

SERIAL="emulator-5554"
if [ -n "${ANDROID_SERIAL:-}" ]; then
  check_serial "$ANDROID_SERIAL" ANDROID_SERIAL
  SERIAL="$ANDROID_SERIAL"
fi
if [ "${1:-}" = "-s" ]; then
  check_serial "${2:-}" -s
  SERIAL="$2"
  shift 2
fi

find_adb() {
  command -v adb && return
  local props sdk
  props="$(git rev-parse --show-toplevel 2>/dev/null)/local.properties"
  # sdk.dir is a properties value: C\:\\Users\\me\\Sdk
  sdk="$(sed -n 's/^sdk\.dir=//p' "$props" 2>/dev/null | tr -d '\r' | sed 's/\\\(.\)/\1/g; s#\\#/#g')"
  for sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$sdk"; do
    [ -n "$sdk" ] || continue
    command -v "${sdk//\\//}/platform-tools/adb" && return
  done
  return 1
}

# Every adb call goes through here. MSYS_NO_PATHCONV keeps Git Bash from rewriting /sdcard/...
dev() { MSYS_NO_PATHCONV=1 "$ADB" -s "$SERIAL" "$@" </dev/null; }

connect() {
  ADB="$(find_adb)" || die "adb not found on PATH, in ANDROID_HOME or through sdk.dir"
  [ "$(dev get-state 2>/dev/null | tr -d '\r')" = device ] || die "$SERIAL is not running"
}

find_python() {
  local p
  for p in python3 python; do "$p" -c '' >/dev/null 2>&1 && { PYTHON="$p"; return; }; done
  die "python not found"
}

# ui <text|focused|match> [needle]: reads the current screen.
ui() {
  local xml="" try
  for try in 1 2 3; do
    # The dump fails while the screen is animating. Remove the last one, so it is never read as new.
    xml="$(dev exec-out "rm -f /sdcard/emulator-sh.xml; uiautomator dump /sdcard/emulator-sh.xml >/dev/null 2>&1; cat /sdcard/emulator-sh.xml 2>/dev/null; rm -f /sdcard/emulator-sh.xml")"
    [ -n "$xml" ] && break
    sleep 1
  done
  [ -n "$xml" ] || { echo "emulator.sh: could not read the screen" >&2; return 2; }
  printf '%s' "$xml" | "$PYTHON" -c '
import sys, xml.etree.ElementTree as ET
sys.stdout.reconfigure(encoding="utf-8", newline="\n")
mode, needle = sys.argv[1], sys.argv[2]
root = ET.fromstring(sys.stdin.buffer.read())

def label(n):
    return " ".join((n.get("text") or n.get("content-desc") or "").split())

# A focused container can hold a whole list: leave out what belongs to another focusable node.
def own(n):
    out = [label(n)]
    for c in n:
        if c.get("focusable") != "true":
            out += own(c)
    return [t for t in out if t]

if mode == "text":
    for n in root.iter():
        if label(n):
            print(label(n))
    sys.exit(0)

focused = [n for n in root.iter() if n.get("focused") == "true"]
focused = [n for n in focused if not any(d is not n and d.get("focused") == "true" for d in n.iter())]
if mode == "match":
    focused = [n for n in focused if needle in " | ".join(own(n))]
for n in focused:
    print("%s  [%s %s]" % (" | ".join(own(n)) or "(no text)", n.get("class"), n.get("bounds")))
sys.exit(0 if focused else 1)
' "$1" "${2:-}"
}

key() { dev shell input keyevent "$1"; }

move() {
  local key="" text="${2:-}" max="${3:-20}" i=0 rc
  case "${1:-}" in
    up) key=DPAD_UP ;; down) key=DPAD_DOWN ;; left) key=DPAD_LEFT ;; right) key=DPAD_RIGHT ;;
    *) die "move needs up, down, left or right" ;;
  esac
  [ -n "$text" ] || die "move needs a text"
  [[ "$max" =~ ^[0-9]+$ ]] || die "max must be a number"
  while :; do
    ui match "$text"; rc=$?
    [ "$rc" -eq 1 ] || return "$rc"
    [ "$i" -lt "$max" ] || break
    key "$key" || return 1
    i=$((i + 1))
    sleep 0.4
  done
  echo "emulator.sh: '$text' did not get focus after $max x $1. Focused: $(ui focused)" >&2
  return 1
}

select_focused() {
  [ -n "${1:-}" ] || die "select needs a text"
  local rc
  ui match "$1"; rc=$?
  [ "$rc" -eq 0 ] && { key DPAD_CENTER; return; }
  [ "$rc" -eq 1 ] && echo "emulator.sh: not selecting, '$1' does not have focus. Focused: $(ui focused)" >&2
  return "$rc"
}

screenshot() {
  local file="${1:-}"
  [ -n "$file" ] || file="$(mktemp -d)/screen.png"
  dev exec-out screencap -p > "$file" && [ -s "$file" ] || die "screenshot failed"
  cygpath -m "$file" 2>/dev/null || echo "$file"
}

set_package() {
  PACKAGE="${1:-be.ondie.nuvioanime.debug}"
  [[ "$PACKAGE" =~ ^[A-Za-z0-9._]+$ ]] || die "not a package name: $PACKAGE"
}

open_link() {
  [ -n "${1:-}" ] || die "link needs a uri"
  set_package "${2:-}"
  local out q="'\\''"
  # The emulator's own shell parses this line, so the uri is quoted for it.
  out="$(dev shell "am start -W -a android.intent.action.VIEW -d '${1//\'/$q}' -p $PACKAGE" 2>&1 | tr -d '\r')"
  echo "$out"
  # am exits 0 even when nothing opens the link.
  case "$out" in *"Status: ok"*) ;; *) return 1 ;; esac
}

recents() {
  set_package "${1:-}"
  local task pid
  task="$(dev shell dumpsys activity activities | tr -d '\r' | grep 'Hist ' | grep -F " $PACKAGE/" | grep -oE ' t[0-9]+' | head -1 | tr -d ' t')"
  [ -n "$task" ] || die "$PACKAGE has no open task"
  key HOME || return 1
  sleep 3
  dev shell am kill "$PACKAGE"
  sleep 2
  pid="$(dev shell pidof "$PACKAGE" | tr -d '\r')"
  # Locking a task brings it to the front with its saved state; unlock it straight away.
  dev shell am task lock "$task"
  dev shell am task lock stop
  [ -z "$pid" ] || die "task $task is back, but $PACKAGE was not killed first (pid $pid)"
  echo "task $task is back after its process was killed"
}

cmd="${1:-}"
[ $# -gt 0 ] && shift
case "$cmd" in
  screenshot|link|recents) connect ;;
  text|focused|move|select) connect; find_python ;;
  -h|--help|help) usage; exit 0 ;;
  *) usage >&2; exit 2 ;;
esac
case "$cmd" in
  screenshot) screenshot "$@" ;;
  text) ui text ;;
  focused) ui focused || die "nothing has focus" ;;
  move) move "$@" ;;
  select) select_focused "$@" ;;
  link) open_link "$@" ;;
  recents) recents "$@" ;;
esac
