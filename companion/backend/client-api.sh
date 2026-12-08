#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Companion-only file API. No boot hooks or policy-view ownership.
set -eu
umask 077
BASE=${RESUSFS_DATA_DIR:-/data/adb/ReSuSFS}
MOD=${RESUSFS_MODDIR:-/data/adb/modules/ReSuSFS}
fail() { echo "$*" >&2; exit 64; }
. "${0%/*}/locking.sh"
[ "$#" -ge 2 ] || fail 'Expected operation and configuration key'
operation=$1
key=$2
if [ "$operation" = apply-all ];then
 [ "$#" = 2 ] && [ "$key" = all ] || fail 'Expected apply-all all'
 [ -d "$BASE" ] && [ ! -L "$BASE" ] || fail 'Configuration directory unavailable'
 write_lock;trap write_unlock EXIT
 sh "$MOD/ReSuSFS.sh" --action 9>&-
 exit
fi
if [ "$operation" = summary ]; then
 [ "$#" = 2 ] && [ "$key" = all ] || fail 'Expected summary all'
 [ -d "$BASE" ] && [ ! -L "$BASE" ] || fail 'Configuration directory unavailable'
 for key in sus_paths sus_paths_loop sus_maps kstat_paths open_redirect uname cmdline_bootconfig; do
  file="$key.txt";[ "$key" != cmdline_bootconfig ] || file=cmdline_or_bootconfig.txt
  path="$BASE/$file"
  [ ! -L "$path" ] || fail 'Refusing symlink configuration'
  if [ -f "$path" ]; then count=$(awk '{sub(/#.*/, "");if($0 ~ /[^[:space:]]/)count++} END {print count+0}' "$path");else count=0;fi
  printf '%s=%s\n' "$key" "$count"
 done
 exit 0
fi
case "$key" in
 sus_paths|sus_paths_loop|sus_maps|kstat_paths|open_redirect|uname|config) file="$key.txt" ;;
 cmdline_bootconfig) file=cmdline_or_bootconfig.txt ;;
 scripts_postfs|scripts_bootcompleted|scripts_cron) file="$key.txt" ;;
 script:*)
  name=${key#script:}
  case "$name" in ''|.*|*[!A-Za-z0-9_.-]*|*..*) fail 'Invalid script name' ;; esac
  case "$name" in *.sh) : ;; *) fail 'Expected .sh script' ;; esac
  [ "${#name}" -le 120 ] || fail 'Script name too long'
  [ -d "$BASE/scripts" ] && [ ! -L "$BASE/scripts" ] || fail 'Script directory unavailable'
  file="scripts/$name"
  ;;
 *) fail 'Unknown configuration key' ;;
esac
[ -d "$BASE" ] && [ ! -L "$BASE" ] || fail 'Configuration directory unavailable'
path="$BASE/$file"
[ ! -L "$path" ] || fail 'Refusing symlink configuration'
[ ! -e "$path" ] || [ -f "$path" ] || fail 'Not a regular configuration file'
revision() { if [ -f "$path" ]; then sha256sum "$path" | cut -d ' ' -f 1; else printf 'missing\n'; fi; }
transfer_file() {
 transfers=${RESUSFS_TRANSFER_DIR:-${0%/*}/../transfers}
 [ -d "$transfers" ] && [ ! -L "$transfers" ] || fail 'Transfer directory unavailable'
 case "$1" in transfer.????????????) : ;; *) fail 'Invalid transfer id' ;; esac
 case "$1" in *[!A-Za-z0-9.]*) fail 'Invalid transfer id' ;; esac
 transfer="$transfers/$1"
 [ -d "$transfer" ] && [ ! -L "$transfer" ] || fail 'Transfer not found'
 staged="$transfer/file.txt"
 [ -f "$staged" ] && [ ! -L "$staged" ] || fail 'Expected regular staged text file'
}
finish_save() {
 # Preserve an existing file's ownership/mode, and retain its exact recovery copy.
 if [ -f "$path" ];then
  backup=$(mktemp "$BASE/.companion-before-save.XXXXXX")
  cp -p "$path" "$backup"
  chown "$(stat -c %u "$path"):$(stat -c %g "$path")" "$temporary"
  chmod "$(stat -c %a "$path")" "$temporary"
 fi
 mv -f "$temporary" "$path";temporary=''
 revision
}
case "$operation" in
 revision) [ "$#" = 2 ] || fail 'Unexpected arguments';revision ;;
 read)
  [ "$#" = 2 ] || fail 'Unexpected arguments'
  revision
  if [ -f "$path" ]; then
   [ "$(wc -c < "$path")" -le 32768 ] || fail 'Configuration exceeds editor limit (32 KiB)'
   base64 < "$path"
  fi
  ;;
 write)
  [ "$#" = 4 ] || fail 'Expected revision and base64 content'
  expected=$3
  [ "${#4}" -le 43692 ] || fail 'Configuration exceeds editor limit (32 KiB)'
  write_lock
  temporary=''
  trap '[ -z "$temporary" ] || rm -f "$temporary"; write_unlock' EXIT
  trap 'exit 130' INT TERM HUP
  [ "$(revision)" = "$expected" ] || fail 'File changed since opening. Reload before saving.'
  temporary=$(mktemp "$BASE/.companion-save.XXXXXX")
  printf '%s' "$4" | base64 -d > "$temporary" || fail 'Invalid base64 content'
  [ "$(wc -c < "$temporary")" -le 32768 ] || fail 'Configuration exceeds editor limit (32 KiB)'
  finish_save
  ;;
 read-transfer)
  [ "$#" = 3 ] || fail 'Expected transfer id'
  transfer_file "$3"
  if [ -f "$path" ];then [ "$(stat -c %s "$path")" -le 8388608 ] || fail 'File exceeds 8 MiB editor limit';fi
  before=$(revision)
  if [ -f "$path" ];then
   head -c 8388609 "$path" > "$staged"
   [ "$(wc -c < "$staged")" -le 8388608 ] || fail 'File exceeds 8 MiB editor limit'
   [ "$(sha256sum "$staged" | cut -d ' ' -f 1)" = "$before" ] || fail 'File changed while reading; reload'
  else : > "$staged";fi
  [ "$(revision)" = "$before" ] || fail 'File changed while reading; reload'
  printf '%s\nbytes=%s\n' "$before" "$(wc -c < "$staged")"
  ;;
 write-transfer)
  [ "$#" = 4 ] || fail 'Expected revision and transfer id'
  expected=$3;transfer_file "$4"
  [ "$(wc -c < "$staged")" -le 8388608 ] || fail 'File exceeds 8 MiB editor limit'
  write_lock;temporary=''
  trap '[ -z "$temporary" ] || rm -f "$temporary";write_unlock' EXIT
  trap 'exit 130' INT TERM HUP
  [ ! -L "$path" ] && { [ ! -e "$path" ] || [ -f "$path" ]; } || fail 'Unsafe save target'
  [ "$(revision)" = "$expected" ] || fail 'File changed since opening. Reload before saving.'
  temporary=$(mktemp "$BASE/.companion-save.XXXXXX")
  head -c 8388609 "$staged" > "$temporary"
  [ "$(wc -c < "$temporary")" -le 8388608 ] || fail 'File exceeds 8 MiB editor limit'
  [ "$(revision)" = "$expected" ] || fail 'File changed while preparing save'
  finish_save
  ;;
 apply)
  write_lock
  trap write_unlock EXIT
  [ "$#" = 2 ] || fail 'Unexpected arguments'
  case "$key" in
   sus_paths) flag=--apply-sus-paths ;;
   sus_paths_loop) flag=--apply-sus-paths-loop ;;
   sus_maps) flag=--apply-sus-maps ;;
   kstat_paths) flag=--apply-kstat-add ;;
   open_redirect) flag=--apply-open-redirect ;;
   uname) flag=--apply-uname ;;
   cmdline_bootconfig) flag=--apply-cmdline-bootconfig ;;
   script:*|scripts_postfs|scripts_bootcompleted|scripts_cron) fail 'Not an applicable configuration key' ;;
   config) sh "$MOD/ReSuSFS.sh" --apply-toggles early "$path" 9>&-; sh "$MOD/ReSuSFS.sh" --apply-toggles late "$path" 9>&-;exit ;;
  esac
  sh "$MOD/ReSuSFS.sh" "$flag" "$path" 9>&-
  ;;
 *) fail 'Unknown operation' ;;
esac
