#!/bin/bash
# One VSPEED-3b bench run of the real ChunkSendAhead: AHEAD=true|false sets sendChunksAhead (the config file must exist from an earlier run). Usage: run.sh <tag> <spread true|false> ; env: RD (render distance, default 10) RUN_TIMEOUT EXTRA_MODS (jar paths) EXTRA_PROPS
B=/root/bench; G=$B/client/game; TAG=$1; SPREAD=$2
OUT=$B/results3b2/$TAG; rm -rf $OUT; mkdir -p $OUT $G/mods $G/config
rm -f $G/mods/*.jar; cp $B/vs3b2.jar $G/mods/; for j in $EXTRA_MODS; do cp "$j" $G/mods/; done
rm -rf $G/saves && mkdir -p $G/saves && cp -r $B/srv/world $G/saves/vs3 && rm -f $G/saves/vs3/session.lock
python3 - "$G/options.txt" "${RD:-10}" <<'PY'
import sys, os
p = sys.argv[1]
want = {'renderDistance': sys.argv[2], 'simulationDistance': '5', 'maxFps': '30', 'pauseOnLostFocus': 'false', 'graphicsMode': '0', 'soundCategory_master': '0.0', 'onboardAccessibility': 'false', 'tutorialStep': 'none'}
lines = open(p).read().splitlines() if os.path.exists(p) else []
seen = set()
for i, l in enumerate(lines):
    k = l.split(':', 1)[0]
    if k in want: lines[i] = k + ':' + want[k]; seen.add(k)
lines += [k + ':' + v for k, v in want.items() if k not in seen]
open(p, 'w').write('\n'.join(lines) + '\n')
PY
C=$G/config/radaraddon-vsahead.toml
if [ -f $C ]; then sed -i -E "s/spreadChunkSends = (true|false)/spreadChunkSends = $SPREAD/; s/sendChunksAhead = (true|false)/sendChunksAhead = ${AHEAD:-true}/" $C; else printf 'spreadChunkSends = %s\n' $SPREAD > $C; fi
rm -f $G/vs3.log
T0=$(date +%s)
export EXTRA_JVM="-Dvs3.on=true $EXTRA_PROPS"
(cd $G && LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe timeout ${RUN_TIMEOUT:-480} xvfb-run -a -s "-screen 0 1280x720x24" bash $B/launch.sh > $OUT/out.txt 2>&1)
echo "run $TAG exit $? after $(( $(date +%s) - T0 )) s"
pkill -9 -f "Dvs3.on=" 2>/dev/null; sleep 2
cp $G/vs3.log $C $OUT/ 2>/dev/null; cp $G/logs/latest.log $OUT/ 2>/dev/null; cp $B/vs3b2.jar.src.txt $OUT/
grep -E "^(MIXIN|CONFIG|FLY|HOLD|EXPECT|HOLES|SUMMARY|STATUS|EXIT)" $OUT/vs3.log 2>/dev/null | cut -c1-400
