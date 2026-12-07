#!/bin/sh
MODDIR=${0%/*}
[ ! -f "$MODDIR/policy_text.sh" ] || sh "$MODDIR/policy_text.sh" disable
rm -f /data/adb/ksu/bin/ksu_susfs
rm -f /data/adb/ksu/bin/ReSuSFS

# EOF
