#!/bin/bash
# One single-player DH-B2 bench run. Usage: run.sh <tag> <jar> ; env: RD (8) CAM (250) START (40) FLY (40) RUN_TIMEOUT (480)
# World: /root/bench/srv/world (vanilla 1.20.1 server, seed 12345, spawn 0,0) with its forced chunks dropped; fresh copy each run,
# DH's LOD database starts empty each run. PNGs and logs go to /root/bench/dhp2/<tag>/.
B=/root/bench; G=$B/client/game-dh; TAG=$1; JAR=$2
OUT=$B/dhp2/$TAG; rm -rf $OUT; mkdir -p $OUT $G/mods $G/config
rm -f $G/mods/*.jar; cp $JAR $G/mods/radaraddon-bench.jar; cp $B/dl/dh/dh245.jar $G/mods/
rm -rf $G/saves $G/screenshots $G/Distant_Horizons_server_data && mkdir -p $G/saves && cp -r $B/srv/world $G/saves/dh && rm -f $G/saves/dh/session.lock $G/saves/dh/data/chunks.dat
python3 - "$G/options.txt" "${RD:-8}" <<'PY'
import sys, os
p = sys.argv[1]
want = {'renderDistance': sys.argv[2], 'simulationDistance': '5', 'maxFps': '30', 'pauseOnLostFocus': 'false', 'graphicsMode': '0', 'soundCategory_master': '0.0', 'onboardAccessibility': 'false', 'tutorialStep': 'none', 'fov': '0.0'}
lines = open(p).read().splitlines() if os.path.exists(p) else []
seen = set()
for i, l in enumerate(lines):
    k = l.split(':', 1)[0]
    if k in want: lines[i] = k + ':' + want[k]; seen.add(k)
lines += [k + ':' + v for k, v in want.items() if k not in seen]
open(p, 'w').write('\n'.join(lines) + '\n')
PY
# (camera-only flight: the player stays at spawn and the server answers only within rangeBlocks of the player; the camera ends
# 10 km out, so the bench widens it; RANGE=6144 for the default)
C=$G/config/radaraddon-dhground.toml
[ -f $C ] && sed -i -E "s/rangeBlocks = [0-9]+/rangeBlocks = ${RANGE:-16384}/" $C
[ -f $C ] || printf '[server]\n\trangeBlocks = %s\n' ${RANGE:-16384} > $C
rm -f $G/dhp2.log $G/dhp2-diag.txt
T0=$(date +%s)
export EXTRA_JVM="-Ddhp2.on=true -Ddhp2.tag=$TAG -Ddhp2.which=${WHICH:-after} -Ddhp2.cam=${CAM:-250} -Ddhp2.start=${START:-40} -Ddhp2.fly=${FLY:-40} $EXTRA_PROPS"
(cd $G && LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe timeout ${RUN_TIMEOUT:-480} xvfb-run -a -s "-screen 0 1280x720x24" bash $B/launch-dh.sh > $OUT/out.txt 2>&1)
echo "run $TAG exit $? after $(( $(date +%s) - T0 )) s"
pkill -9 -f "Ddhp2.on=" 2>/dev/null; sleep 2
cp $G/dhp2.log $G/dhp2-diag.txt $G/logs/latest.log $OUT/ 2>/dev/null; cp $G/screenshots/*.png $OUT/ 2>/dev/null; cp $G/config/radaraddon-dhground.toml $OUT/ 2>/dev/null
ls $OUT/*.png 2>/dev/null | wc -l
grep -E "^(JOINED|CAMERA|SHOT|EXIT)" $OUT/dhp2.log
