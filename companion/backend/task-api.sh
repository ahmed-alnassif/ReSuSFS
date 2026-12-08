#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Bounded, detached UserHub tasks. Cancellation targets only the recorded group.
set -eu
umask 077
BASE=${RESUSFS_DATA_DIR:-/data/adb/ReSuSFS}
TASKS="$BASE/.companion-tasks"
fail() { echo "$*" >&2; exit 64; }
regular() { [ -f "$1" ] && [ ! -L "$1" ] || fail 'Expected regular file'; }
identity() { sed 's/.*) //' "/proc/$1/stat" 2>/dev/null | awk '{print $3 " " $20}'; }
alive() {
 [ -r "$job/identity" ] || return 1
 read -r pid started < "$job/identity"
 case "$pid:$started" in *[!0-9:]*|:*) return 1 ;; esac
 current=$(identity "$pid")
 [ "$current" = "$pid $started" ]
}
[ -d "$BASE" ] && [ ! -L "$BASE" ] || fail 'Data directory unavailable'
[ ! -L "$TASKS" ] || fail 'Refusing linked task directory'
operation=${1:-}
case "$operation" in
 list)
  [ "$#" = 1 ] || fail 'Unexpected arguments'
  [ -d "$TASKS" ] || exit 0
  for directory in "$TASKS"/task.*; do
   [ -d "$directory" ] && [ ! -L "$directory" ] || continue
   regular "$directory/name"
   printf '%s\t' "${directory##*/}";base64 < "$directory/name" | tr -d '\n';printf '\n'
  done
  ;;
 start)
  [ "$#" = 2 ] || fail 'Expected script name'
  name=$2
  case "$name" in ''|.*|*[!A-Za-z0-9_.-]*|*..*) fail 'Invalid script name' ;; esac
  case "$name" in *.sh) : ;; *) fail 'Expected .sh script' ;; esac
  [ ! -L "$BASE/scripts" ] || fail 'Refusing linked script directory'
  regular "$BASE/scripts/$name"
  mkdir -p "$TASKS"
  job=$(mktemp -d "$TASKS/task.XXXXXX")
  cp "$BASE/scripts/$name" "$job/script.sh"
  printf '%s\n' "$name" > "$job/name"
  # Explicitly sever interpreter pipes so a task cannot stall root transport.
  setsid sh "$0" worker "${job##*/}" </dev/null >/dev/null 2>&1 &
  attempts=0
  while [ ! -f "$job/identity" ]; do
   attempts=$((attempts+1));[ "$attempts" -le 30 ] || fail "Task launch uncertain: ${job##*/}. Inspect tasks; do not blindly retry."
   sleep 0.1
  done
  printf '%s\n' "${job##*/}"
  ;;
 worker|poll|cancel)
  [ "$#" = 2 ] || fail 'Expected task id'
  case "$2" in task.??????) : ;; *) fail 'Invalid task id' ;; esac
  case "$2" in *[!A-Za-z0-9.]*) fail 'Invalid task id' ;; esac
  job="$TASKS/$2"
  [ -d "$job" ] && [ ! -L "$job" ] || fail 'Task not found'
  if [ "$operation" = worker ]; then
   # The session leader must be its own process group, otherwise refuse launch.
   current=$(identity "$$");set -- $current
   [ "$1" = "$$" ] || fail 'Task process group unavailable'
   printf '%s %s\n' "$$" "$2" > "$job/identity.tmp"
   mv "$job/identity.tmp" "$job/identity"
   # Limit script file output to at most 1 MiB (POSIX 512-byte blocks).
   set +e
   (ulimit -f 2048; sh "$BASE/scripts/$(cat "$job/name")") > "$job/output" 2>&1
   result=$?
   printf '%s\n' "$result" > "$job/exit.tmp"
   mv "$job/exit.tmp" "$job/exit"
  elif [ "$operation" = cancel ]; then
   [ ! -f "$job/exit" ] || { echo 'Task already completed';exit 0; }
   alive || fail 'Task process identity is no longer active; nothing signalled'
   : > "$job/cancel-requested"
   kill -TERM "-$pid"
   echo 'Cancellation requested for the recorded task group.'
  else
   if [ -f "$job/exit" ]; then printf 'state=done\nexit=';cat "$job/exit"
   elif alive; then echo 'state=running'
   elif [ -f "$job/exit" ]; then printf 'state=done\nexit=';cat "$job/exit"
   elif [ -f "$job/cancel-requested" ]; then echo 'state=cancelled'
   else echo 'state=interrupted';fi
   printf 'bytes='
   if [ -f "$job/output" ]; then wc -c < "$job/output";else echo 0;fi
   printf 'output='
   if [ -f "$job/output" ]; then tail -c 49152 "$job/output" | base64 | tr -d '\n';fi
   printf '\n'
  fi
  ;;
 *) fail 'Expected start, poll or cancel' ;;
esac
