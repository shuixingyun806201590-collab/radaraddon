#!/usr/bin/env bash
set -euo pipefail
# WSLg may expose a read-only socket directory. Only mount inside this process tree.
if [[ -z ${AAMMED_MOUNT:-} ]] && mountpoint -q /tmp/.X11-unix && [[ ! -w /tmp/.X11-unix ]]; then
  export AAMMED_MOUNT=1
  exec unshare --mount --propagation private bash -c 'mount -t tmpfs -o mode=1777 tmpfs /tmp/.X11-unix && exec bash "$@"' _ "$0" "$@"
fi
export TK017_HOME=${TK017_HOME:-/root/director-native-tk}
export TK017_VERSION=${TK017_VERSION:-1.20.1-forge-47.3.32}
export ALSOFT_DRIVERS=null
unset TK017_DEPLOY_TARGET
out="$PWD/build/aammed"
test -f "$out/check-aammed.jar"
exec 9>"$out/single.lock"
flock -n 9 || { echo 'A medium probe is already running'; exit 1; }
# Submit one cold task only when both pool slots and the player client are idle.
PYTHONPATH=tools/ai/tk017_pool python3 -B - <<'PY'
from player_guard import PlayerGuard
from pool import MOCK, ROOT, SLOTS, try_slot
if MOCK:
    raise SystemExit('Expected the actual TK-017 pool')
PlayerGuard().check(force=True)
if any((ROOT / 'queue').glob('*.json')) or any((ROOT / 'running').glob('*.json')):
    raise SystemExit('TK017_BUSY another task is queued or running')
for n, path in enumerate(SLOTS):
    if path.exists():
        handle = try_slot(n)
        if handle is None:
            raise SystemExit(f'TK017_BUSY slot {n} is in use')
        handle.close()
PY
task="aammed-$(date +%s%N)"
mkdir "$out/$task"
echo "$task" > "$out/latest"
echo "MEDPROBE_TASK $task"
bash tools/ai/tk017_pool/tk017_submit.sh --task-id "$task" --jar "$out/check-aammed.jar" \
  --vs2 --mode java_restart --out "$out/$task" --resolution 1280x720x24 \
  --scene '{"await_marker":"aammed.done","timeout_seconds":720,"settle_ticks":5,"set_time":6000,"set_weather":"clear","hide_gui":true,"grab_screenshot":false}'
python3 -B tools/ai/aammed/verify.py "$out/$task"
