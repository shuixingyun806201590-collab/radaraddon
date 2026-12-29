#!/usr/bin/env bash
set -euo pipefail
if [[ -z ${IFF_MOUNT:-} ]] && mountpoint -q /tmp/.X11-unix && [[ ! -w /tmp/.X11-unix ]]; then
  export IFF_MOUNT=1
  exec unshare --mount --propagation private bash -c 'mount -t tmpfs -o mode=1777 tmpfs /tmp/.X11-unix && exec bash "$@"' _ "$0" "$@"
fi
export TK017_HOME="${TK017_HOME:-/root/corps-tk}" TK017_VERSION=1.20.1-forge-47.3.32 ALSOFT_DRIVERS=null
unset TK017_DEPLOY_TARGET
id="${1:?unique TK-017 task id required}"
[[ "$id" =~ ^[a-zA-Z0-9_-]+$ ]] || exit 2
out="$PWD/build/vslod/$id"
mkdir -p "$out"
python3 -B -c 'import sys;sys.path.insert(0,"tools/ai/tk017_pool");from player_guard import PlayerGuard; PlayerGuard().check(force=True)'
bash tools/ai/tk017_pool/tk017_submit.sh --task-id "$id" --jar "$PWD/build/vslod/check-vslod.jar" --vs2 --mode java_restart --out "$out" --scene '{"await_marker":"vessel.done","timeout_seconds":480,"settle_ticks":6,"hide_gui":true,"grab_screenshot":true}' --resolution 1280x720x24
