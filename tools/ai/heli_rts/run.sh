#!/usr/bin/env bash
set -euo pipefail
if [[ -z ${HELI_MOUNT:-} ]] && mountpoint -q /tmp/.X11-unix && [[ ! -w /tmp/.X11-unix ]]; then
  export HELI_MOUNT=1
  exec unshare --mount --propagation private bash -c 'mount -t tmpfs -o mode=1777 tmpfs /tmp/.X11-unix && exec bash "$@"' _ "$0" "$@"
fi
export TK017_HOME=/root/director-native-tk TK017_VERSION=1.20.1-forge-47.3.32 ALSOFT_DRIVERS=null
unset TK017_DEPLOY_TARGET
id="${1:?unique TK-017 task id required}"
[[ "$id" =~ ^[a-zA-Z0-9_-]+$ ]] || exit 2
out="$PWD/build/heli-suite/$id"
mkdir "$out"
bash tools/ai/tk017_pool/tk017_submit.sh --task-id "$id" --jar "$PWD/build/heli-suite/check-heli-suite.jar" --vs2 --mode java_restart --out "$out" --scene '{"await_marker":"heli.done","timeout_seconds":1250,"settle_ticks":6,"hide_gui":false,"expect_screen":"TacticalRadioScreen","grab_screenshot":true}' --resolution "${HELI_RESOLUTION:-960x540x24}"
