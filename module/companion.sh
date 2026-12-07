#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Narrow root API for the native client. Driver-owned context settings stay with the driver.
set -eu
MOD=${RESUSFS_MODDIR:-/data/adb/modules/ReSuSFS}
LKM=${RESUSFS_LKM_DIR:-/data/adb/modules/susfs_guard_lkm}
PROC=${RESUSFS_PROC:-/proc}
CTX_LIST=${RESUSFS_CTX_LIST:-/data/adb/susfs_guard_lkm/selinux_ctx.txt}
action=${1:-status}
status() {
 echo 'name=ReSuSFS'
 if [ -r "$MOD/module.prop" ]; then
  while IFS='=' read -r key value; do case "$key" in version|author) printf '%s=%s\n' "$key" "$value" ;; esac; done < "$MOD/module.prop"
 fi
 echo "kernel=$(uname -r)"
 if [ -r "$PROC/susfs_path" ] || [ -r "$PROC/susfs_open_redirect" ]; then
  echo 'loaded=1';echo 'card=ReSuSFS configured with a running SUSFS provider'
 else echo 'loaded=0';echo 'card=SUSFS control interfaces unavailable'; fi
 if [ -r "$PROC/susfs_selinux_ctx" ]; then echo 'contexts_supported=1';else echo 'contexts_supported=0';fi
}
case "$action" in
 status) status ;;
 contexts)
  case "${2:-list}" in
   list) [ ! -r "$CTX_LIST" ] || cat "$CTX_LIST" ;;
   runtime) [ ! -r "$PROC/susfs_selinux_ctx" ] || cat "$PROC/susfs_selinux_ctx" ;;
   add|remove)
    [ "$#" = 3 ] && [ -f "$LKM/selinux_ctx.sh" ] && [ -e "$PROC/susfs_selinux_ctx" ] || { echo 'Driver context controls unavailable' >&2;exit 1; }
    case "$3" in ''|*[!A-Za-z0-9_]*) exit 64 ;; esac
    [ "${#3}" -le 63 ] || exit 64
    exec sh "$LKM/selinux_ctx.sh" "$2" "$3"
    ;;
   *) exit 64 ;;
  esac
  ;;
 check)
  status
  echo '--- Policy text views ---'
  sh "$MOD/policy_text.sh" status
  echo '--- Driver-owned SELinux context hooks ---'
  [ ! -r "$PROC/susfs_selinux_ctx" ] || cat "$PROC/susfs_selinux_ctx"
  ;;
 *) echo 'usage: companion.sh status|contexts list|contexts runtime|contexts add TYPE|contexts remove TYPE|check' >&2;exit 64 ;;
esac
