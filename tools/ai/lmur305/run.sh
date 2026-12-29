#!/usr/bin/env bash
set -euo pipefail
if [[ -z ${LMUR_MOUNT:-} ]] && mountpoint -q /tmp/.X11-unix && [[ ! -w /tmp/.X11-unix ]]; then
  export LMUR_MOUNT=1
  exec unshare --mount --propagation private bash -c 'mount -t tmpfs -o mode=1777 tmpfs /tmp/.X11-unix && exec bash "$@"' _ "$0" "$@"
fi
export TK017_HOME=${TK017_HOME:-/root/director-native-tk}
export TK017_VERSION=${TK017_VERSION:-1.20.1-forge-47.3.32}
export ALSOFT_DRIVERS=null
unset TK017_DEPLOY_TARGET
# Respect the player's session and avoid submitting while another pool client is live.
PYTHONPATH=tools/ai/tk017_pool python3 -B - <<'PY'
from player_guard import PlayerGuard
from pool import ROOT, SLOTS, try_slot
PlayerGuard().check(force=True)
if any((ROOT / "queue").glob("*.json")):
    raise SystemExit("TK017 busy: another task is queued")
for n, path in enumerate(SLOTS):
    if path.exists():
        handle = try_slot(n)
        if handle is None:
            raise SystemExit(f"TK017 busy: slot {n} in use")
        handle.close()
PY
task="lmur305-$(date +%s%N)"
out="$PWD/build/lmur305/$task"
mkdir "$out"
echo "$task" > "$PWD/build/lmur305/latest"
bash tools/ai/tk017_pool/tk017_submit.sh --task-id "$task" --jar "$PWD/build/lmur305/check-lmur305.jar" \
  --vs2 --mode java_restart --out "$out" --resolution 1280x720x24 \
  --scene '{"await_marker":"lmur305.done","timeout_seconds":720,"settle_ticks":5,"set_time":6000,"set_weather":"clear","hide_gui":false,"grab_screenshot":false}'
python3 -B tools/ai/lmur305/verify.py "$out"
