#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Sourced by client helpers. Kernel locks disappear when the last holder exits.
_flock() {
 # Android mksh may mark persistent descriptors close-on-exec. Explicitly
 # duplicate the selected descriptor in the actual external command.
 if command -v flock >/dev/null 2>&1;then
  case "$2" in 8) flock "$@" 8>&8 ;; 9) flock "$@" 9>&9 ;; *) fail 'Invalid lock descriptor' ;; esac
 elif [ -x /data/adb/ksu/bin/busybox ];then
  case "$2" in 8) /data/adb/ksu/bin/busybox flock "$@" 8>&8 ;; 9) /data/adb/ksu/bin/busybox flock "$@" 9>&9 ;; *) fail 'Invalid lock descriptor' ;; esac
 else fail 'Advisory locking is unavailable on this device';fi
}
check_lock_file() {
 [ ! -L "$1" ] && { [ ! -e "$1" ] || [ -f "$1" ]; } || fail 'Unsafe advisory lock file'
}
write_lock() {
 [ ! -d "$BASE/.companion-write-lock" ] || fail 'A legacy preview writer lock exists; inspect that writer before migration'
 check_lock_file "$BASE/.companion-write.lock"
 exec 9>>"$BASE/.companion-write.lock"
 _flock -n 9 || fail 'Another companion write is in progress'
}
write_unlock() { _flock -u 9 2>/dev/null || :;exec 9>&-; }
preview_lock() {
 check_lock_file "$transfer/.preview.lock"
 exec 8>>"$transfer/.preview.lock"
 _flock -n 8 || fail 'Preview already in progress'
}
preview_unlock() { _flock -u 8 2>/dev/null || :;exec 8>&-; }
