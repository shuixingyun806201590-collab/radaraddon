#!/bin/bash
set -euo pipefail
cd "$(dirname "$(realpath "$0")")/../../.."
export B="$PWD/build/fob-tk"
if [[ -z ${FOB_NS:-} ]] && mountpoint -q /tmp/.X11-unix && [[ ! -w /tmp/.X11-unix ]];then
  export FOB_NS=1
  exec unshare --mount --propagation private bash -c 'mount -t tmpfs -o mode=1777 tmpfs /tmp/.X11-unix && exec bash "$@"' _ "$PWD/tools/ai/fob_cop/run.sh" "$@"
fi
export TK017_HOME=${TK017_HOME:-/root/director-native-tk} TK017_VERSION=1.20.1-forge-47.3.32 ALSOFT_DRIVERS=null TK017_DRIVER=$B/fob-driver.jar
unset TK017_DEPLOY_TARGET
python3 -B -c 'from tools.ai.tk017_pool.player_guard import PlayerGuard; PlayerGuard().check(force=True)'
for slot in 0 1; do
  if [[ -e /tmp/tk017_pool/slots/slot_$slot.lock ]];then
    flock -n "/tmp/tk017_pool/slots/slot_$slot.lock" true || { echo "TK-017 busy"; exit 2; }
  fi
done
id="fob-cop-$(date +%s%N)"
mkdir -p "$B/$id"
bash tools/ai/tk017_pool/tk017_submit.sh --task-id "$id" --jar "$PWD/build/libs/early-warning-1.0.0-alpha.jar" --vs2 --mode java_restart --scene "{\"await_marker\":\"$id.done\",\"timeout_seconds\":420,\"settle_ticks\":5,\"hide_gui\":false,\"grab_screenshot\":true}" --resolution 1600x900x24 --out "$B/$id"
