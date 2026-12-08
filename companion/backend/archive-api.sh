#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Transfer bridge only. Archive extraction is unprivileged and separately validated.
set -eu
umask 077
BASE=${RESUSFS_DATA_DIR:-/data/adb/ReSuSFS}
TRANSFERS=${RESUSFS_TRANSFER_DIR:-${0%/*}/../transfers}
fail() { echo "$*" >&2; exit 64; }
. "${0%/*}/locking.sh"
regular() { [ -f "$1" ] && [ ! -L "$1" ] || fail 'Expected regular transfer file'; }
[ "$#" -ge 2 ] && [ "$#" -le 3 ] || fail 'Expected archive operation and transfer id'
[ -d "$BASE" ] && [ ! -L "$BASE" ] || fail 'Configuration directory unavailable'
[ -d "$TRANSFERS" ] && [ ! -L "$TRANSFERS" ] || fail 'Transfer directory unavailable'
TRANSFERS=$(cd "$TRANSFERS" && pwd -P)
case "$2" in transfer.????????????) : ;; *) fail 'Invalid transfer id' ;; esac
case "$2" in *[!A-Za-z0-9.]*) fail 'Invalid transfer id' ;; esac
transfer="$TRANSFERS/$2"
[ -d "$transfer" ] && [ ! -L "$transfer" ] || fail 'Transfer not found'
BASE=$(cd "$BASE" && pwd -P)
checksum() { sha256sum "$1" | cut -d ' ' -f 1; }
tar_command() {
 if [ -x /data/adb/ksu/bin/busybox ]; then /data/adb/ksu/bin/busybox tar "$@";else tar "$@";fi
}
validate_path() {
 path=$(printf '%s' "$1" | base64 -d) || fail 'Invalid path encoding'
 [ -n "$path" ] && [ "${#path}" -le 1024 ] || fail 'Invalid path length'
 [ "$(printf '%s' "$path" | base64 | tr -d '\n')" = "$1" ] || fail 'Noncanonical path encoding'
 case "$path" in /*|..|../*|*/../*|*/..|.|./*|*/./*|*/.|*//*|*\\*|.companion-*) fail 'Unsafe restore path' ;; esac
 if printf '%s' "$path" | LC_ALL=C grep '[[:cntrl:]]' >/dev/null;then fail 'Control character in restore path';fi
}
# Every existing ancestor must be a directory, and no ancestor may be a link.
check_parents() {
 root=$1;remaining=$path;prefix=$root
 while :; do
  component=${remaining%%/*};prefix="$prefix/$component"
  [ ! -L "$prefix" ] || fail 'Restore path contains a symlink'
  if [ "$remaining" = "$component" ];then [ ! -e "$prefix" ] || [ -f "$prefix" ] || fail 'Restore target is not a regular file';break;fi
  [ ! -e "$prefix" ] || [ -d "$prefix" ] || fail 'Restore ancestor is not a directory'
  remaining=${remaining#*/}
 done
}
current_revision() {
 if [ -f "$BASE/$path" ] && [ ! -L "$BASE/$path" ];then checksum "$BASE/$path";else printf 'missing\n';fi
}
ensure_parents() {
 remaining=$path;prefix=$BASE;relative=''
 while [ "$remaining" != "${remaining%%/*}" ];do
  component=${remaining%%/*};prefix="$prefix/$component"
  if [ -z "$relative" ];then relative=$component;else relative="$relative/$component";fi
  if [ ! -d "$prefix" ];then
   printf '%s' "$relative" | base64 | tr -d '\n' >> "$recovery/directories"
   printf '\n' >> "$recovery/directories"
   mkdir "$prefix"
  fi
  remaining=${remaining#*/}
 done
}
rollback_files() {
 errors=0
 [ -f "$recovery/journal" ] && [ ! -L "$recovery/journal" ] || return 1
 while IFS=' ' read -r index old desired encoded temporary_name;do
  case "$index" in ''|*[!0-9]*) errors=1;continue ;; esac
  if ! (validate_path "$encoded" && check_parents "$BASE");then errors=1;continue;fi
  validate_path "$encoded"
  target="$BASE/$path";parent=${target%/*}
  current=$(current_revision)
  if [ "$current" = "$desired" ];then
   if [ "$old" = missing ];then rm -f "$target" || errors=1
   elif [ -f "$recovery/originals/$index" ] && [ ! -L "$recovery/originals/$index" ] && [ "$(checksum "$recovery/originals/$index")" = "$old" ];then
    undo=$(mktemp "$parent/.companion-undo.XXXXXX") || { errors=1;continue; }
    if ! cp -p "$recovery/originals/$index" "$undo" || ! mv -f "$undo" "$target";then rm -f "$undo";errors=1;fi
   else echo 'Recovery copy missing or changed; no overwrite performed' >&2;errors=1;fi
  elif [ "$current" != "$old" ];then
   echo 'A restored target changed externally; rollback left it untouched' >&2;errors=1
  fi
  case "$temporary_name" in *[!A-Za-z0-9._-]*) errors=1;continue ;; esac
  case "$temporary_name" in .companion-restore-file.??????) rm -f "$parent/$temporary_name" || errors=1 ;; *) errors=1 ;; esac
 done < "$recovery/journal"
 if [ -f "$recovery/directories" ] && [ ! -L "$recovery/directories" ];then
  awk '{lines[NR]=$0} END {for(i=NR;i>0;i--)print lines[i]}' "$recovery/directories" > "$recovery/reverse-directories"
  while IFS= read -r encoded;do
   if ! (validate_path "$encoded");then errors=1;continue;fi
   validate_path "$encoded";rmdir "$BASE/$path" 2>/dev/null || :
  done < "$recovery/reverse-directories"
 fi
 [ "$errors" = 0 ]
}
restore_cleanup() {
 result=$?;trap - EXIT
 if [ "$committed" = 0 ] && [ -n "$recovery" ];then
  if rollback_files;then echo 'Restore failed; saved-file changes rolled back' >&2
  else echo 'Restore failed; rollback has conflicts. Recovery files retained.' >&2;fi
 fi
 [ -z "$temporary" ] || rm -f "$temporary"
 write_unlock
 exit "$result"
}
case "$1" in
 export)
  [ "$#" = 2 ] || fail 'Unexpected export arguments'
  regular "$transfer/archive.tar.gz"
  # Exclude task journals/recovery copies from user configuration exports.
  if [ -n "$(find "$BASE" -path "$BASE/.companion-*" -prune -o ! -type f ! -type d -print)" ];then fail 'Configuration includes links or special files; export requires regular files';fi
  tar_command -czf "$transfer/archive.tar.gz" --exclude='./.companion-*' -C "$BASE" .
  printf 'sha256=%s\nbytes=%s\n' "$(checksum "$transfer/archive.tar.gz")" "$(wc -c < "$transfer/archive.tar.gz")"
  ;;
 preview)
  [ "$#" = 2 ] || fail 'Unexpected preview arguments'
  regular "$transfer/manifest"
  [ -d "$transfer/data" ] && [ ! -L "$transfer/data" ] || fail 'Validated extraction unavailable'
  preview_lock
  temporary=$(mktemp "$transfer/.plan.XXXXXX");names=$(mktemp "$transfer/.names.XXXXXX")
  trap 'rm -f "$temporary" "$names";preview_unlock' EXIT
  trap 'exit 130' INT TERM HUP
  printf 'manifest %s\n' "$(checksum "$transfer/manifest")" > "$temporary"
  count=0;bytes=0;existing=0
  while IFS=' ' read -r hash size encoded extra; do
   [ -n "$hash" ] && [ -z "$extra" ] || fail 'Invalid manifest entry'
   case "$hash" in *[!0-9a-f]*) fail 'Invalid file hash' ;; esac
   [ "${#hash}" = 64 ] || fail 'Invalid file hash length'
   case "$size" in ''|*[!0-9]*) fail 'Invalid file size' ;; esac
   [ "${#size}" -le 8 ] && [ "$size" -le 8388608 ] || fail 'File exceeds restore limit'
   case "$encoded" in ''|*[!A-Za-z0-9+/=]*) fail 'Invalid encoded path' ;; esac
   validate_path "$encoded"
   if grep -Fx "$encoded" "$names" >/dev/null;then fail 'Duplicate restore path';fi
   printf '%s\n' "$encoded" >> "$names"
   check_parents "$transfer/data";source="$transfer/data/$path";regular "$source"
   [ "$(wc -c < "$source")" = "$size" ] && [ "$(checksum "$source")" = "$hash" ] || fail 'Staged file changed after validation'
   check_parents "$BASE"
   old=missing
   if [ -f "$BASE/$path" ];then old=$(checksum "$BASE/$path");existing=$((existing+1));fi
   printf '%s %s %s %s\n' "$old" "$hash" "$size" "$encoded" >> "$temporary"
   count=$((count+1));bytes=$((bytes+size))
   [ "$count" -le 2048 ] && [ "$bytes" -le 33554432 ] || fail 'Restore exceeds limits'
  done < "$transfer/manifest"
  [ "$count" -gt 0 ] || fail 'Archive contains no restorable files'
  mv -f "$temporary" "$transfer/plan"
  printf 'plan=%s\nfiles=%s\nexisting=%s\nnew=%s\nbytes=%s\n' "$(checksum "$transfer/plan")" "$count" "$existing" "$((count-existing))" "$bytes"
  ;;
 commit|rollback)
  write_lock
  committed=0;recovery='';temporary=''
  trap restore_cleanup EXIT
  trap 'exit 130' INT TERM HUP
  if [ "$1" = rollback ];then
   [ "$#" = 2 ] || fail 'Unexpected rollback arguments'
   regular "$transfer/recovery"
   name=$(cat "$transfer/recovery")
   case "$name" in .companion-restore.??????) : ;; *) fail 'Invalid recovery id' ;; esac
   case "$name" in *[!A-Za-z0-9._-]*) fail 'Invalid recovery id' ;; esac
   recovery="$BASE/$name"
   [ -d "$recovery" ] && [ ! -L "$recovery" ] || fail 'Recovery directory unavailable'
   # A rollback failure must not trigger a second automatic replay.
   committed=1
   rollback_files || fail 'Rollback has conflicts; changed files were left untouched'
   echo 'state=rolled_back'
   exit 0
  fi
  [ "$#" = 3 ] || fail 'Commit requires the reviewed plan digest'
  case "$3" in *[!0-9a-f]*) fail 'Invalid reviewed plan digest' ;; esac
  [ "${#3}" = 64 ] || fail 'Invalid reviewed plan digest length'
  regular "$transfer/plan"
  [ "$(checksum "$transfer/plan")" = "$3" ] || fail 'Restore plan changed; preview again'
  # Rebuild the complete plan under the shared companion write lock.
  sh "$0" preview "$2" >/dev/null
  [ "$(checksum "$transfer/plan")" = "$3" ] || fail 'Configuration changed after preview; no files restored'
  recovery=$(mktemp -d "$BASE/.companion-restore.XXXXXX")
  mkdir "$recovery/originals"
  : > "$recovery/journal";: > "$recovery/directories"
  printf '%s\n' "${recovery##*/}" > "$transfer/recovery"
  tar_command -czf "$recovery/before.tar.gz" --exclude='./.companion-*' -C "$BASE" .
  cp "$transfer/plan" "$recovery/plan"
  index=0
  while IFS=' ' read -r old desired size encoded;do
   [ "$old" != manifest ] || continue
   [ "$old" != "$desired" ] || continue
   validate_path "$encoded";check_parents "$BASE";check_parents "$transfer/data"
   [ "$(current_revision)" = "$old" ] || fail 'Target changed while preparing restore'
   [ "$(checksum "$transfer/data/$path")" = "$desired" ] || fail 'Staged file changed while preparing restore'
   index=$((index+1));target="$BASE/$path"
   if [ "$old" != missing ];then cp -p "$target" "$recovery/originals/$index";fi
   ensure_parents;parent=${target%/*}
   temporary=$(mktemp "$parent/.companion-restore-file.XXXXXX")
   printf '%s %s %s %s %s\n' "$index" "$old" "$desired" "$encoded" "${temporary##*/}" >> "$recovery/journal"
   cp "$transfer/data/$path" "$temporary"
   if [ "$old" != missing ];then
    chown "$(stat -c %u "$target"):$(stat -c %g "$target")" "$temporary"
    chmod "$(stat -c %a "$target")" "$temporary"
   else chmod 600 "$temporary";fi
   temporary=''
  done < "$recovery/plan"
  count=0
  while IFS=' ' read -r index old desired encoded temporary_name;do
   validate_path "$encoded";check_parents "$BASE";target="$BASE/$path";parent=${target%/*}
   [ "$(current_revision)" = "$old" ] || fail 'Target changed before replacement'
   [ "$(checksum "$parent/$temporary_name")" = "$desired" ] || fail 'Prepared replacement changed'
   mv -f "$parent/$temporary_name" "$target"
   count=$((count+1))
   # Test-only failure injection is disabled in the Android default environment.
   if [ "${RESUSFS_TEST_PAUSE_AFTER:-0}" = "$count" ];then kill -STOP "$$";fi
   if [ "${RESUSFS_TEST_FAIL_AFTER:-0}" = "$count" ];then fail 'Injected restore failure';fi
  done < "$recovery/journal"
  committed=1
  printf 'state=restored\nwritten=%s\nrecovery=%s\n' "$count" "${recovery##*/}"
  echo 'runtime=unchanged; apply configurations and sync schedules explicitly'
  ;;
 *) fail 'Unknown archive operation' ;;
esac
