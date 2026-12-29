#!/usr/bin/env bash
set -euo pipefail
if [[ -z ${CANNON20_MOUNT:-} ]] && mountpoint -q /tmp/.X11-unix && [[ ! -w /tmp/.X11-unix ]]; then
  export CANNON20_MOUNT=1
  exec unshare --mount --propagation private bash -c 'mount -t tmpfs -o mode=1777 tmpfs /tmp/.X11-unix && exec bash "$@"' _ "$0" "$@"
fi
export TK017_HOME=/root/director-native-tk TK017_VERSION=1.20.1-forge-47.3.32 ALSOFT_DRIVERS=null
export TK017_JAVA="$PWD/tools/ai/close3/exclusive-java.sh"
unset TK017_DEPLOY_TARGET
test -x "$TK017_JAVA"
test -x /usr/bin/xdotool
PYTHONPATH=tools/ai/tk017_pool python3 -B - <<'PY'
from player_guard import PlayerGuard
from pool import ROOT, SLOTS, try_slot
PlayerGuard().check(force=True)
for folder in ("queue", "running"):
    if any((ROOT / folder).glob("*.json")):
        raise SystemExit("TK-017 busy: " + folder)
for n, path in enumerate(SLOTS):
    if path.exists():
        handle = try_slot(n)
        if handle is None:
            raise SystemExit(f"TK-017 busy: slot {n}")
        handle.close()
PY
task="cannonseat-$(date +%s%N)"
out="$PWD/build/cannon20/$task"
mkdir "$out"
echo "$task" > build/cannon20/latest
# Forward to the existing exclusive-slot guard with one additional JVM property.
printf '#!/usr/bin/env bash\nexec %q -Dcannon20.seat=true "$@"\n' "$TK017_JAVA" > "$out/seat-java"
chmod +x "$out/seat-java"
export TK017_JAVA="$out/seat-java"
bash tools/ai/tk017_pool/tk017_submit.sh --task-id "$task" --jar "$PWD/build/cannon20/check-cannon20.jar" \
  --vs2 --ui --mode java_restart --resolution 1280x720x24 --out "$out" \
  --scene '{"await_marker":"cannonseat.done","timeout_seconds":900,"settle_ticks":5,"set_time":6000,"set_weather":"clear","grab_screenshot":false}'
python3 -B - "$out/$task-screenshots" "$out/$task.log" <<'PY'
from pathlib import Path
import sys
files = sorted(Path(sys.argv[1]).glob('*.png'))
trace = Path(sys.argv[2]).read_text(encoding='utf-8', errors='replace')
for line in trace.splitlines():
    if 'CSEAT_' in line:
        print(line)
for token in ('C20_DONE PASS', 'CSEAT_BOARD PASS', 'CSEAT_RADAR PASS', 'CSEAT_VIEW PASS seat ', 'CSEAT_VIEW PASS short ',
              'CSEAT_VIEW PASS long ', 'CSEAT_DONE PASS'):
    if token not in trace:
        raise SystemExit("Missing " + token)
for token, count in [('C20_VT_REJECT PASS', 5), ('C20_VT_LOAD PASS', 3), ('C20_VT_BURST PASS', 3), ('C20_VT_CONTACT PASS', 1)]:
    if trace.count(token) != count:
        raise SystemExit(f"Expected {count} occurrences of {token}, got {trace.count(token)}")
if [f.name[:2] for f in files] != [f'{n:02}' for n in range(1, 15)] or len({f.read_bytes() for f in files}) != 14:
    raise SystemExit("Expected twelve C20 images plus two distinct T views")
PY
