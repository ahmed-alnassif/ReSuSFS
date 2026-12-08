#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu
umask 077
BASE=${RESUSFS_DATA_DIR:-/data/adb/ReSuSFS}
MOD=${RESUSFS_MODDIR:-/data/adb/modules/ReSuSFS}
fail() { echo "$*" >&2; exit 64; }
. "${0%/*}/locking.sh"
[ -d "$BASE" ] && [ ! -L "$BASE" ] || fail 'Data directory unavailable'
DIR="$BASE/scripts"
[ ! -L "$DIR" ] || fail 'Refusing linked script directory'
operation=${1:-list}
valid_name() {
 case "$1" in ''|.*|*[!A-Za-z0-9_.-]*|*..*) fail 'Invalid script name' ;; esac
 case "$1" in *.sh) : ;; *) fail 'Expected .sh script' ;; esac
 [ "${#1}" -le 120 ] || fail 'Script name too long'
}
regular() { [ ! -L "$1" ] && { [ ! -e "$1" ] || [ -f "$1" ]; } || fail 'Refusing linked or non-regular file'; }
encode() { base64 | tr -d '\n'; }
lock() {
 write_lock
 temporary=''
 trap '[ -z "$temporary" ] || rm -f "$temporary"; write_unlock' EXIT
 trap 'exit 130' INT TERM HUP
}
case "$operation" in
 list)
  [ "$#" = 1 ] || fail 'Unexpected arguments'
  [ -d "$DIR" ] || exit 0
  regular "$BASE/cron.log"
  cron_records=''
  if [ -f "$BASE/cron.log" ];then
   cron_records=$(awk '
    /^\[[^]]+\] END [A-Za-z0-9_.-]+ exit=-?[0-9]+$/ {
     start=index($0,"] END ");rest=substr($0,start+6);split(rest,fields," ");last[fields[1]]=$0
    }
    END {for(name in last)printf "%s\t%s\n",name,last[name]}
   ' "$BASE/cron.log")
  fi
  for path in "$DIR"/*.sh; do
   [ -f "$path" ] && [ ! -L "$path" ] || continue
   name=${path##*/}
   # Unsafe legacy filenames are not executed/edited by this client.
   case "$name" in .*|*[!A-Za-z0-9_.-]*|*..*) continue ;; esac
   printf '%s\t%s' "$name" "$(stat -c %Y "$path")"
   for field in title author desc tags; do
    value=$(awk -v field="$field" '
     BEGIN {prefix="#" field "="}
     index($0,prefix)==1 {print substr($0,length(prefix)+1);exit}
     $0 !~ /^[[:space:]]*(#|$)/ {exit}
    ' "$path")
    printf '\t'; printf '%s' "$value" | encode
   done
   for stage in postfs bootcompleted; do
    state="$BASE/scripts_$stage.txt";regular "$state"
    if [ -f "$state" ] && grep -Fx "$name" "$state" >/dev/null; then printf '\t1';else printf '\t0';fi
   done
   state="$BASE/scripts_cron.txt";regular "$state"
   printf '\t'
   if [ -f "$state" ]; then awk -v name="$name" '$NF==name {printf "%s %s %s %s %s",$1,$2,$3,$4,$5}' "$state" | encode;fi
   printf '\t'
   if [ -n "$cron_records" ];then printf '%s\n' "$cron_records" | awk -F '\t' -v name="$name" '$1==name {printf "%s",$2}' | encode;fi
   printf '\n'
  done
  ;;
 logs)
  [ "$#" = 2 ] || fail 'Expected script name or all'
  name=$2
  [ "$name" = all ] || valid_name "$name"
  log="$BASE/cron.log";regular "$log"
  [ -f "$log" ] || exit 0
  if [ "$name" = all ]; then tail -c 65536 "$log"
  else
   # Fixed suffix comparisons avoid treating script names as regular expressions.
   awk -v name="$name" '
    index($0,"] START ") && substr($0,length($0)-length(name)+1)==name {printing=1}
    printing {print}
    index($0,"] END " name " exit=") {printing=0}
   ' "$log" | tail -c 65536
  fi
  ;;
 clear-logs)
  [ "$#" = 2 ] && [ "$2" = all ] || fail 'Only clearing the combined scheduler log is supported'
  log="$BASE/cron.log";regular "$log";lock
  if [ -f "$log" ]; then backup=$(mktemp "$BASE/.companion-before-log.XXXXXX");cp -p "$log" "$backup";: > "$log";fi
  echo 'Combined scheduler log cleared; recovery copy retained.'
  ;;
 sync-schedules)
  [ "$#" = 1 ] || fail 'Unexpected arguments'
  lock
  sh "$MOD/ReSuSFS.sh" --sync-cron-scripts 9>&-
  ;;
 init)
  [ "$#" = 1 ] || fail 'Unexpected arguments'
  mkdir -p "$DIR"
  ;;
 stage)
  [ "$#" = 4 ] || fail 'Expected script, stage, and enabled flag'
  name=$2;valid_name "$name"
  regular "$DIR/$name";[ -f "$DIR/$name" ] || fail 'Script missing'
  case "$3" in postfs|bootcompleted) target="$BASE/scripts_$3.txt" ;; *) fail 'Unknown boot stage' ;; esac
  case "$4" in 0|1) : ;; *) fail 'Invalid enabled flag' ;; esac
  regular "$target";lock
  temporary=$(mktemp "$BASE/.companion-stage.XXXXXX")
  if [ -f "$target" ]; then
   awk -v name="$name" '$0 != name && $0 != "!" name {print}' "$target" > "$temporary"
   backup=$(mktemp "$BASE/.companion-before-stage.XXXXXX");cp -p "$target" "$backup"
  fi
  if [ "$4" = 1 ]; then printf '%s\n' "$name" >> "$temporary"; else printf '!%s\n' "$name" >> "$temporary"; fi
  mv "$temporary" "$target";temporary=''
  echo 'Boot setting saved; existing running processes are unchanged.'
  ;;
 delete)
  [ "$#" = 3 ] || fail 'Expected script and revision'
  name=$2;valid_name "$name";path="$DIR/$name";regular "$path"
  [ -f "$path" ] || fail 'Script missing'
  lock
  [ "$(sha256sum "$path" | cut -d ' ' -f 1)" = "$3" ] || fail 'Script changed; reload before deletion'
  # Refuse deletion of referenced scripts, avoiding a partial multi-file change.
  for stage in scripts_postfs scripts_bootcompleted; do
   file="$BASE/$stage.txt";regular "$file"
   if [ -f "$file" ] && grep -Fx "$name" "$file" >/dev/null; then fail 'Disable boot settings before deleting'; fi
  done
  file="$BASE/scripts_cron.txt";regular "$file"
  if [ -f "$file" ] && awk -v name="$name" '$NF==name {found=1} END {exit !found}' "$file"; then fail 'Remove schedule before deleting'; fi
  backup=$(mktemp "$BASE/.companion-deleted-script.XXXXXX");cp -p "$path" "$backup"
  rm "$path"
  echo 'Script deleted; recovery copy retained.'
  ;;
 schedule)
  [ "$#" = 4 ] || fail 'Expected script, schedule type and value'
  name=$2;valid_name "$name";regular "$DIR/$name";[ -f "$DIR/$name" ] || fail 'Script missing'
  value=$4
  case "$3" in
   off) expression='' ;;
   minutes|hours)
    case "$value" in ''|*[!0-9]*) fail 'Invalid interval' ;; esac
    [ "${#value}" -le 2 ] && [ "$value" -ge 1 ] || fail 'Invalid interval'
    if [ "$3" = minutes ]; then [ "$value" -le 59 ] || fail 'Maximum 59 minutes';expression="*/$value * * * *"
    else [ "$value" -le 23 ] || fail 'Maximum 23 hours';expression="0 */$value * * *";fi
    ;;
   daily)
    case "$value" in [0-2][0-9]:[0-5][0-9]) : ;; *) fail 'Expected HH:MM' ;; esac
    hour=${value%:*};minute=${value#*:}
    hour=${hour#0};minute=${minute#0};hour=${hour:-0};minute=${minute:-0}
    [ "$hour" -le 23 ] || fail 'Invalid hour'
    expression="$minute $hour * * *"
    ;;
   *) fail 'Unknown schedule type' ;;
  esac
  target="$BASE/scripts_cron.txt";regular "$target";lock
  temporary=$(mktemp "$BASE/.companion-cron.XXXXXX")
  if [ -f "$target" ]; then
   awk -v name="$name" '$NF != name {print}' "$target" > "$temporary"
   backup=$(mktemp "$BASE/.companion-before-cron.XXXXXX");cp -p "$target" "$backup"
  fi
  [ -z "$expression" ] || printf '%s %s\n' "$expression" "$name" >> "$temporary"
  mv "$temporary" "$target";temporary=''
  echo 'Schedule saved. Requesting existing backend sync; verify scheduler output below.'
  sh "$MOD/ReSuSFS.sh" --sync-cron-scripts 9>&-
  ;;
 *) fail 'Unknown UserHub operation' ;;
esac
