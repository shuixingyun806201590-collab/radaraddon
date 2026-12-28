#!/usr/bin/env bash
set -euo pipefail
if [[ -z ${OPTICS_MOUNT:-} ]] && mountpoint -q /tmp/.X11-unix && [[ ! -w /tmp/.X11-unix ]]; then
  export OPTICS_MOUNT=1
  exec unshare --mount --propagation private bash -c 'mount -t tmpfs -o mode=1777 tmpfs /tmp/.X11-unix && exec bash "$@"' _ "$0" "$@"
fi
export TK017_HOME=/root/director-native-tk TK017_VERSION=1.20.1-forge-47.3.32 ALSOFT_DRIVERS=null
unset TK017_DEPLOY_TARGET
task=opt28-$(date +%s)
out="$PWD/build/optics28/$task"
mkdir "$out"
echo "$task" > "$PWD/build/optics28/latest"
bash tools/ai/tk017_pool/tk017_submit.sh --task-id "$task" --jar "$PWD/build/optics28/check-optics28.jar" --vs2 --mode java_restart --out "$out" --scene '{"await_marker":"optics28.done","timeout_seconds":580,"settle_ticks":10,"hide_gui":false,"set_time":10500,"set_weather":"clear"}' --resolution 1280x720x24
