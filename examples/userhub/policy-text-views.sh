#!/system/bin/sh
#title=Policy text views
#author=nataphon-ktsystems
#desc=Create filtered public policy text copies using owned app-scoped SUSFS redirects
#tags=susfs,compatibility,policy
# SPDX-License-Identifier: GPL-3.0-only
# Explicit app-scoped text views. Does not load or modify SELinux policy.
set -eu
STATE=${POLICY_STATE:-/data/adb/ReSuSFS/policy_text}
NODE=${POLICY_NODE:-/proc/susfs_open_redirect}
FILES='/vendor/etc/selinux/vendor_sepolicy.cil /system_ext/etc/selinux/system_ext_sepolicy.cil /vendor/etc/selinux/vendor_file_contexts'
RULES="$STATE/rules"
CACHE=${POLICY_CACHE:-/data/local/tmp/resusfs-policy-text}
MODE="$STATE/enabled"
SOURCE_ROOT=${POLICY_SOURCE_ROOT:-}
LABEL_LS=${POLICY_LABEL_LS:-/system/bin/ls}
CHCON=${POLICY_CHCON:-/system/bin/chcon}
LOCK=${POLICY_LOCK:-/dev/.resusfs_policy_text.lock}
cmd=${1:-apply}
fail() { echo "$*" >&2; exit 1; }
valid() {
 case "$1" in ''|*[!A-Za-z0-9_]*) return 1 ;; esac
 [ ${#1} -le 63 ] && [ ${#1} = ${#2} ] || return 1
 case "$2" in ''|*[!A-Za-z0-9_]*) return 1 ;; esac
 [ "$1" != "$2" ]
}
validate_rules() {
 [ -s "$RULES" ] || fail 'Configure at least one literal replacement first'
 count=0
 while IFS='|' read -r from to rest || [ -n "$from" ]; do
  [ -z "$rest" ] && valid "$from" "$to" || fail 'Invalid replacement: use equal-length ASCII identifiers'
  count=$((count + 1)); [ "$count" -le 32 ] || fail 'At most 32 replacements are supported'
 done < "$RULES"
}
# Remove only a redirect whose current destination is still our copy. Never clear a table.
remove_owned() {
 [ -w "$NODE" ] || return 0
 for target in $FILES; do
  copy="$CACHE/${target##*/}"
  if grep -F "$target -> $copy uid=3 " "$NODE" >/dev/null 2>&1; then
   printf 'del %s\n' "$target" > "$NODE" || return 1
  fi
 done
}
apply() {
 if [ ! -f "$MODE" ] || [ "$(cat "$MODE")" != 1 ]; then remove_owned; return; fi
 validate_rules
 [ -w "$NODE" ] || fail 'SUSFS redirect interface unavailable; saved configuration is pending'
 # Validate every source and collision before preparing or registering any view.
 for target in $FILES; do
  source="$SOURCE_ROOT$target"
  [ -f "$source" ] && [ -r "$source" ] || fail "Policy text unavailable: $target"
  permission=$(stat -c %a "$source")
  case "$permission" in *[4567]) ;; *) fail "Source is not public: $target" ;; esac
  existing=$(awk -v p="$target -> " 'index($0,p)==1 {print}' "$NODE")
  case "$existing" in ''|"$target -> $CACHE/${target##*/} uid=3 "*) ;; *) fail "Another redirect owns $target" ;; esac
 done
 [ ! -L "$CACHE" ] || fail 'View directory must not be a symlink'
 mkdir -p "$CACHE"
 [ "$(stat -c %u "$CACHE")" = "$(id -u)" ] || fail 'View directory has a different owner'
 # The public copies must be outside /data/adb, which apps cannot traverse.
 chmod 0711 "$CACHE"
 for target in $FILES; do
  source="$SOURCE_ROOT$target"; copy="$CACHE/${target##*/}"
  awk -F '|' '
   NR==FNR {a[++n]=$1; b[n]=$2; next}
   {line=$0; for(i=1;i<=n;i++){out=""; tail=line; while((p=index(tail,a[i]))>0){out=out substr(tail,1,p-1) b[i];tail=substr(tail,p+length(a[i]));} line=out tail;} print line}
  ' "$RULES" "$source" > "$copy.new"
  # awk appends a final newline; reject rather than silently change file length.
  [ "$(stat -c %s "$source")" = "$(stat -c %s "$copy.new")" ] || fail "Output length differs: $target"
  chmod 0644 "$copy.new"
  label=$("$LABEL_LS" -Zd "$source" | awk '{print $1}')
  case "$label" in u:object_r:*) "$CHCON" "$label" "$copy.new" ;; *) fail "Cannot read label: $target" ;; esac
 done
 for target in $FILES; do
  copy="$CACHE/${target##*/}"
  # Do not replace an inode while a redirect still references it.
  if grep -F "$target -> $copy uid=3 " "$NODE" >/dev/null 2>&1; then
   printf 'del %s\n' "$target" > "$NODE"
  fi
  mv "$copy.new" "$copy"
  printf 'add_open_redirect %s %s 3\n' "$target" "$copy" > "$NODE"
 done
 cp "$RULES" "$STATE/applied_rules.new"
 mv "$STATE/applied_rules.new" "$STATE/applied_rules"
}
status() {
 enabled=0; [ ! -f "$MODE" ] || enabled=$(cat "$MODE")
 echo "enabled=$enabled"
 count=0; [ ! -f "$RULES" ] || count=$(wc -l < "$RULES" | tr -d ' ')
 echo "saved_rules=$count"
 active=0
 if [ -r "$NODE" ]; then
  echo 'runtime_supported=1'
  for target in $FILES; do
   if grep -F "$target -> $CACHE/${target##*/} uid=3 " "$NODE" >/dev/null 2>&1; then active=$((active+1)); fi
  done
 else echo 'runtime_supported=0'; fi
 echo "active_files=$active"
 matching=0
 if [ -f "$RULES" ] && [ -f "$STATE/applied_rules" ] && cmp -s "$RULES" "$STATE/applied_rules"; then matching=1; fi
 echo "rules_match=$matching"
 [ ! -f "$RULES" ] || while IFS= read -r line; do printf 'rule=%s\n' "$line"; done < "$RULES"
}
case "$cmd" in status) status; exit ;; esac
umask 077
mkdir -p "$STATE"
# Serialize UI/boot writes; never block boot waiting for another client.
mkdir "$LOCK" 2>/dev/null || fail 'Configuration is busy; retry'
trap 'rm -f "$RULES.new" "$MODE.new"; rmdir "$LOCK"' EXIT
trap 'exit 1' HUP INT TERM
case "$cmd" in
 add)
  [ "$#" = 3 ] && valid "$2" "$3" || fail 'Expected two different equal-length ASCII identifiers'
  if [ -f "$RULES" ] && grep -q "^$2|" "$RULES"; then fail 'That source identifier already has a rule'; fi
  [ ! -f "$RULES" ] || cat "$RULES" > "$RULES.new"
  printf '%s|%s\n' "$2" "$3" >> "$RULES.new"
  [ "$(wc -l < "$RULES.new")" -le 32 ] || fail 'At most 32 replacements are supported'
  mv "$RULES.new" "$RULES"; apply ;;
 remove)
  [ "$#" = 2 ] || fail 'Expected a source identifier'
  case "$2" in ''|*[!A-Za-z0-9_]*) fail 'Invalid identifier' ;; esac
  if [ -f "$RULES" ]; then
   awk -F '|' -v source="$2" '$1 != source' "$RULES" > "$RULES.new"
   [ -s "$RULES.new" ] || { [ ! -f "$MODE" ] || [ "$(cat "$MODE")" != 1 ]; } || fail 'Disable filtering before removing its last rule'
   mv "$RULES.new" "$RULES"
  fi
  apply ;;
 enable) [ "$#" = 1 ] || fail 'No arguments expected'; validate_rules; printf '1\n' > "$MODE.new"; mv "$MODE.new" "$MODE"; apply ;;
 disable) [ "$#" = 1 ] || fail 'No arguments expected'; remove_owned; printf '0\n' > "$MODE.new"; mv "$MODE.new" "$MODE" ;;
 apply) [ "$#" -le 1 ] || fail 'No arguments expected'; apply; status ;;
 *) fail 'usage: policy_text.sh status|add <source> <replacement>|remove <source>|enable|disable|apply' ;;
esac
