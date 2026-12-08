#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Narrow root API for the native client. Driver-owned context settings stay with the driver.
set -eu
MOD=${RESUSFS_MODDIR:-/data/adb/modules/ReSuSFS}
LKM=${RESUSFS_LKM_DIR:-/data/adb/modules/susfs_guard_lkm}
PROC=${RESUSFS_PROC:-/proc}
BASE=${RESUSFS_DATA_DIR:-/data/adb/ReSuSFS}
BIN=${RESUSFS_SUSFS_BIN:-}
# Read a literal configured path; never source/evaluate the module for status.
if [ -z "$BIN" ] && [ -r "$MOD/ReSuSFS.sh" ];then
 while IFS= read -r line;do
  case "$line" in SUSFS_BIN=*)
   BIN=${line#SUSFS_BIN=}
   case "$BIN" in \"*\") BIN=${BIN#\"};BIN=${BIN%\"} ;; \'*\') BIN=${BIN#\'};BIN=${BIN%\'} ;; esac
   case "$BIN" in /*) : ;; *) BIN='' ;; esac
   break
   ;; esac
 done < "$MOD/ReSuSFS.sh"
fi
BIN=${BIN:-/data/adb/ksu/bin/ksu_susfs}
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
 if [ -e "$MOD/disable" ];then echo 'module_disabled=1';else echo 'module_disabled=0';fi
 if [ -x "$BIN" ];then
  echo 'binary_available=1'
  version=$("$BIN" show version 2>/dev/null) || version=''
  variant=$("$BIN" show variant 2>/dev/null) || variant=''
  features=$("$BIN" show enabled_features 2>/dev/null) || features=''
  printf 'susfs_version=%s\nvariant=%s\nfeatures64=' "$version" "$variant"
  printf '%s' "$features" | base64 | tr -d '\n';printf '\n'
 else echo 'binary_available=0';fi
 # Read saved choices without invoking the core's module.prop-writing status path.
 if [ -d "$BASE" ] && [ ! -L "$BASE" ];then
  for key in sus_paths sus_paths_loop sus_maps kstat_paths open_redirect uname cmdline_bootconfig;do
   file="$BASE/$key.txt";[ "$key" != cmdline_bootconfig ] || file="$BASE/cmdline_or_bootconfig.txt"
   if [ -L "$file" ];then printf 'count_%s=unavailable\n' "$key"
   elif [ -f "$file" ];then printf 'count_%s=%s\n' "$key" "$(awk '{sub(/#.*/,"");if($0 ~ /[^[:space:]]/)n++} END{print n+0}' "$file")"
   else printf 'count_%s=0\n' "$key";fi
  done
  enabled=$(
   for stage in postfs bootcompleted;do file="$BASE/scripts_$stage.txt";if [ -f "$file" ] && [ ! -L "$file" ];then cat "$file";printf '\n';fi;done |
    awk '{sub(/#.*/,"");gsub(/^[[:space:]]+|[[:space:]]+$/,"");if($0!="" && $0!~/^!/)names[$0]=1} END{for(name in names)n++;print n+0}'
  )
  printf 'enabled_boot_entries=%s\n' "$enabled"
 fi
}
case "$action" in
 status) status ;;
 reboot) [ "$#" = 1 ] || exit 64;exec "${RESUSFS_REBOOT_CMD:-/system/bin/reboot}" ;;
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
  sh "${0%/*}/policy_text.sh" status || echo 'UserHub policy text script unavailable or status failed'
  echo '--- Driver-owned SELinux context hooks ---'
  [ ! -r "$PROC/susfs_selinux_ctx" ] || cat "$PROC/susfs_selinux_ctx"
  ;;
 *) echo 'usage: companion.sh status|contexts list|contexts runtime|contexts add TYPE|contexts remove TYPE|check|reboot' >&2;exit 64 ;;
esac
