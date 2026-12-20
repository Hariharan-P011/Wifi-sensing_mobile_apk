#!/usr/bin/env bash
# phone.sh — the ONLY allowed way for agents to touch an Android device (emulator or real phone).
# It can act on this app only. It never pulls files, never opens other apps, and on real phones
# it refuses screen reads unless Do Not Disturb is on (so notifications don't leak into screenshots).
#
# Usage: tools/phone.sh <device> <action> [args]
#   device : alias from tools/devices.local (e.g. emu, a11, s21)  ·  "list" shows aliases
#   actions: devices | info | install <apk> | uninstall | start | stop | clear
#            grant <android.permission.X> | revoke <android.permission.X>
#            tap <x> <y> | swipe <x1> <y1> <x2> <y2> [ms] | text <a-z0-9 ._-> | key BACK|ENTER|TAB|DEL
#            screenshot <out.png> | ui <out.xml> | logcat [lines] | crash
set -euo pipefail

PKG="com.example.wifisensemobile"          # TODO(owner): update when the applicationId changes
ACTIVITY="$PKG/.MainActivity"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
ADB="$SDK/platform-tools/adb"
CONF="$HERE/devices.local"

die() { echo "phone.sh: $*" >&2; exit 1; }

[[ -f "$CONF" ]] || die "missing $CONF (lines like: emu=emulator-5554)"
[[ $# -ge 1 ]] || die "usage: phone.sh <device|list> <action> [args]"

if [[ "$1" == "list" ]]; then grep -E '^[a-z0-9]+=' "$CONF" | sed 's/=.*//'; exit 0; fi

ALIAS="$1"; shift
[[ "$ALIAS" =~ ^[a-z0-9]+$ ]] || die "bad device alias"
SERIAL="$(grep -E "^$ALIAS=" "$CONF" | head -1 | cut -d= -f2- | tr -d '\r[:space:]')" || true
[[ -n "$SERIAL" ]] || die "device '$ALIAS' not configured in devices.local"
REAL=1; [[ "$SERIAL" == emulator-* ]] && REAL=0
[[ $# -ge 1 ]] || die "missing action"
ACTION="$1"; shift

a() { MSYS_NO_PATHCONV=1 "$ADB" -s "$SERIAL" "$@"; }

# Output files may only go under the repo or the system temp dir.
safe_out() {
  local p; p="$(realpath -m "$1")"
  local tmp; tmp="$(realpath -m "${TMPDIR:-${TEMP:-/tmp}}")"
  [[ "$p" == "$ROOT"/* || "$p" == "$tmp"/* ]] || die "output path must be inside the repo or temp dir"
  printf '%s' "$p"
}

screen_h() { a shell wm size | tr -d '\r' | grep -oE '[0-9]+x[0-9]+' | tail -1 | cut -dx -f2; }

# Our app must hold input focus (not the launcher, another app, the notification shade or the lock screen).
require_fg() {
  local focus; focus="$(a shell dumpsys window | tr -d '\r' | grep -m1 'mCurrentFocus' || true)"
  [[ "$focus" == *"$PKG/"* ]] || die "refused: our app is not in the foreground"
}

# Real phones: screen reads only with Do Not Disturb on (zen_mode != 0).
require_dnd() {
  [[ $REAL -eq 1 ]] || return 0
  local z; z="$(a shell settings get global zen_mode | tr -d '\r[:space:]')"
  [[ "$z" != "0" && -n "$z" ]] || die "refused: turn on Do Not Disturb on the phone before screen reads"
}

int() { [[ "$1" =~ ^[0-9]+$ ]] || die "not a number: $1"; }

# Keep touches away from the status bar (top) and the gesture bar (bottom).
in_safe_band() {
  local y="$1" h; h="$(screen_h)"
  (( y > h * 4 / 100 && y < h * 94 / 100 )) || die "refused: y=$y too close to the screen edge"
}

case "$ACTION" in
  devices) "$ADB" devices -l ;;
  info)
    for p in ro.product.manufacturer ro.product.model ro.build.version.release ro.build.version.sdk; do
      echo "$p=$(a shell getprop "$p" | tr -d '\r')"; done
    echo "app=$(a shell dumpsys package "$PKG" | tr -d '\r' | grep -m1 versionName || echo 'not installed')"
    echo "arcore=$(a shell pm list packages com.google.ar.core | tr -d '\r')"
    a shell pm list features | tr -d '\r' | grep -E 'sensor\.(stepdetector|gyroscope|accelerometer)|bluetooth_le|camera\.any|wifi$' ;;
  install)
    [[ $# -eq 1 && "$1" == *.apk && -f "$1" ]] || die "install needs an existing .apk"
    AAPT="$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1)aapt"
    name="$("$AAPT" dump badging "$1" 2>/dev/null | grep -m1 -oE "package: name='[^']+'" | cut -d"'" -f2)"
    [[ "$name" == "$PKG" ]] || die "refused: APK package is '$name', not $PKG"
    a install -r "$1" ;;
  uninstall) a uninstall "$PKG" ;;
  start)     a shell am start -n "$ACTIVITY" ;;
  stop)      a shell am force-stop "$PKG" ;;
  clear)     a shell pm clear "$PKG" ;;
  grant|revoke)
    [[ $# -eq 1 && "$1" =~ ^android\.permission\.[A-Z_]+$ ]] || die "permission must be android.permission.NAME"
    a shell pm "$ACTION" "$PKG" "$1" ;;
  tap)
    [[ $# -eq 2 ]] || die "tap <x> <y>"; int "$1"; int "$2"
    require_dnd; require_fg; in_safe_band "$2"; a shell input tap "$1" "$2" ;;
  swipe)
    [[ $# -ge 4 ]] || die "swipe <x1> <y1> <x2> <y2> [ms]"; for v in "$@"; do int "$v"; done
    require_dnd; require_fg; in_safe_band "$2"; in_safe_band "$4"; a shell input swipe "$@" ;;
  text)
    [[ $# -eq 1 && "$1" =~ ^[A-Za-z0-9\ ._-]{1,64}$ ]] || die "text: 1-64 chars of [A-Za-z0-9 ._-]"
    require_dnd; require_fg; a shell input text "${1// /%s}" ;;
  key)
    case "${1:-}" in BACK|ENTER|TAB|DEL) ;; *) die "key must be BACK, ENTER, TAB or DEL";; esac
    require_dnd; require_fg; a shell input keyevent "KEYCODE_$1" ;;
  screenshot)
    [[ $# -eq 1 ]] || die "screenshot <out.png>"; out="$(safe_out "$1")"
    require_dnd; require_fg; a exec-out screencap -p > "$out"; echo "$out" ;;
  ui)
    [[ $# -eq 1 ]] || die "ui <out.xml>"; out="$(safe_out "$1")"
    require_dnd; require_fg
    a shell uiautomator dump /sdcard/phone_sh_ui.xml >/dev/null
    a exec-out cat /sdcard/phone_sh_ui.xml > "$out"; a shell rm -f /sdcard/phone_sh_ui.xml; echo "$out" ;;
  logcat)
    n="${1:-200}"; int "$n"
    pid="$(a shell pidof "$PKG" | tr -d '\r')"; [[ -n "$pid" ]] || die "app not running"
    a logcat -d -t "$n" --pid="$pid" ;;
  crash)
    # Only our own process's crash entries; other apps' crashes are never printed.
    pid="$(a logcat -d -b crash | tr -d '\r' | grep -oE "Process: $PKG, PID: [0-9]+" | tail -1 | grep -oE '[0-9]+$' || true)"
    [[ -n "$pid" ]] && a logcat -d -b crash --pid="$pid" || echo "no crash recorded for $PKG" ;;
  *) die "unknown action '$ACTION'" ;;
esac
