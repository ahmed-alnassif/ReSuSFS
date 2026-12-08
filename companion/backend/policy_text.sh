#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Optional routing adapter only. UserHub owns configuration and implementation.
SCRIPT=${RESUSFS_USERHUB_POLICY:-/data/adb/ReSuSFS/scripts/ReSuSFS_policy-text-views.sh}
[ -f "$SCRIPT" ] && [ ! -L "$SCRIPT" ] || { echo 'Policy text UserHub script is not installed' >&2;exit 69; }
exec sh "$SCRIPT" "$@"
