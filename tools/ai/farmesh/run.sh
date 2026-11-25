#!/bin/bash
# One FAR-MESH bench run, single player. Usage: run.sh <tag> <jar> ; env: NODH=1 (no Distant Horizons), EXTRA_PROPS (-Dfm.*),
# MESH (client mesh key, default false), CLOUDS (true; false for flicker checks), PACK (see below), RD (8), RUN_TIMEOUT (900), DISK (horizonDisk, default true; needs the config file from an earlier run). World: /root/bench/srv/world (seed 12345, spawn 0,0) without its forced chunks, fresh each run. MAXFPS (30, at least 10), KEEPWORLD (0), GAMEDIR and LAUNCH (a second game directory and its launch script, for a run beside another), C2ME (0), WORLD (world: a template under srv/), OLDCFG (a config file to start from).
B=/root/bench; G=${GAMEDIR:-$B/client/game-dh}; TAG=$1; JAR=$2
OUT=$B/fm/$TAG; rm -rf $OUT; mkdir -p $OUT $G/mods $G/config
rm -f $G/mods/*.jar; cp $JAR $G/mods/radaraddon-bench.jar; [ "${NODH:-0}" = 1 ] || cp $B/dl/dh/dh245.jar $G/mods/
# C2ME=1: C2ME for Forge (c2mef 0.2.0+alpha.12, Modrinth) in this run's mods too
if [ "${C2ME:-0}" = 1 ]; then cp $B/dl/c2me/c2meF-0.2.0+alpha.12-all.jar $G/mods/; fi
# PACK=on|off: Oculus 1.8.0 + Embeddium 0.3.31 + BSL v8.4.02.2 (Modrinth), the pack switched on or off at start (FmTest -Dfm.pack switches it later)
rm -rf $G/shaderpacks $G/config/oculus.properties
if [ -n "$PACK" ]; then
  cp $B/dl/oculus/oculus-mc1.20.1-1.8.0.jar $B/dl/emb/embeddium.jar $G/mods/; mkdir -p $G/shaderpacks && cp $B/dl/oculus/BSL_v8.4.02.2.zip $G/shaderpacks/
  [ $PACK = on ] && E=true || E=false; printf "enableShaders=$E\nshaderPack=BSL_v8.4.02.2.zip\n" > $G/config/oculus.properties
fi
# KEEPWORLD=1: the world left as the last run left it (disk cache D's second start); else a fresh copy
if [ "${KEEPWORLD:-0}" = 1 ] && [ -d $G/saves/dh ]; then rm -rf $G/screenshots; rm -f $G/saves/dh/session.lock; else
rm -rf $G/saves $G/screenshots && mkdir -p $G/saves && cp -r $B/srv/${WORLD:-world} $G/saves/dh && rm -f $G/saves/dh/session.lock $G/saves/dh/data/chunks.dat
fi
python3 - "$G/options.txt" "${RD:-8}" "${CLOUDS:-true}" <<'PY'
import sys, os
p = sys.argv[1]
want = {'renderClouds': '"%s"' % sys.argv[3], 'renderDistance': sys.argv[2], 'simulationDistance': '5', 'maxFps': os.environ.get('MAXFPS', '30'), 'pauseOnLostFocus': 'false', 'graphicsMode': '0', 'soundCategory_master': '0.0', 'onboardAccessibility': 'false', 'tutorialStep': 'none', 'fov': '0.0'}
lines = open(p).read().splitlines() if os.path.exists(p) else []
seen = set()
for i, l in enumerate(lines):
    k = l.split(':', 1)[0]
    if k in want: lines[i] = k + ':' + want[k]; seen.add(k)
lines += [k + ':' + v for k, v in want.items() if k not in seen]
open(p, 'w').write('\n'.join(lines) + '\n')
PY
# CLOUDS=false: Distant Horizons' own LOD clouds off too (they drift; vanilla clouds go off by the options above and FmTest)
[ -f $G/config/DistantHorizons.toml ] && sed -i -E "s/enableCloudRendering = (true|false)/enableCloudRendering = ${CLOUDS:-true}/" $G/config/DistantHorizons.toml
C=$G/config/radaraddon-dhground.toml
# CFGRESET=1: no config file (the mod writes its defaults; nothing below changes them)
# (11-25: with no file the CFG / SCFG keys below were never written, so every CFGRESET run ran on the defaults: now a file with
# only the two section heads; the keys below go in, and the mod fills in the rest with its defaults when it loads)
if [ "${CFGRESET:-0}" = 1 ]; then rm -f $C; printf '[server]\n\n[client]\n\tmesh = %s\n' "${MESH:-false}" > $C; fi
# OLDCFG=<file>: this config file as the run's (E2: a config left by an older version)
if [ -n "$OLDCFG" ]; then cp "$OLDCFG" $C; fi
[ -f $C ] && sed -i -E "s/rangeBlocks = [0-9]+/rangeBlocks = ${RANGE:-16384}/; s/mesh = (true|false)/mesh = ${MESH:-false}/; s/horizonDisk = (true|false)/horizonDisk = ${DISK:-true}/" $C
# HOLELOG=true: the client config's meshHoleLog (FAR-MESH hole evidence in the log), added under [client] if the file has no such key yet
if [ -n "$HOLELOG" ] && [ -f $C ]; then
  if grep -q "meshHoleLog" $C; then sed -i -E "s/meshHoleLog = (true|false)/meshHoleLog = $HOLELOG/" $C; else sed -i "s/^\[client\]/[client]\n\tmeshHoleLog = $HOLELOG/" $C; fi
fi
# VERIFY=true|false: the server config's verifyColumnCache (column cache proof mode), added under [server] if missing
if [ -n "$VERIFY" ] && [ -f $C ]; then
  if grep -q "verifyColumnCache" $C; then sed -i -E "s/verifyColumnCache = (true|false)/verifyColumnCache = $VERIFY/" $C; else sed -i "s/^\[server\]/[server]\n\tverifyColumnCache = $VERIFY/" $C; fi
fi
# SLOTS=true|false: the client config's meshTextureSlots, added under [client] if missing
if [ -n "$SLOTS" ] && [ -f $C ]; then
  if grep -q "meshTextureSlots" $C; then sed -i -E "s/meshTextureSlots = (true|false)/meshTextureSlots = $SLOTS/" $C; else sed -i "s/^\[client\]/[client]\n\tmeshTextureSlots = $SLOTS/" $C; fi
fi
# PREFETCH=true|false: the server config's prefetchAhead
if [ -n "$PREFETCH" ] && [ -f $C ]; then
  if grep -q "prefetchAhead" $C; then sed -i -E "s/prefetchAhead = (true|false)/prefetchAhead = $PREFETCH/" $C; else sed -i "s/^\[server\]/[server]\n\tprefetchAhead = $PREFETCH/" $C; fi
fi
# CFG="key=value ...": client keys of the dhground config set (added under [client] if missing), e.g. CFG="meshPlanetKm=150 meshSky=false"
for kv in $CFG; do k=${kv%%=*}; v=${kv#*=}
  if [ -f $C ]; then if grep -qE "^\s*$k = " $C; then sed -i -E "s/^(\s*)$k = .*/\1$k = $v/" $C; else sed -i "s/^\[client\]/[client]\n\t$k = $v/" $C; fi; fi
done
# SCFG="key=value ...": the same for [server] keys (meshFinalDensity, verifyColumnCache, ...)
for kv in $SCFG; do k=${kv%%=*}; v=${kv#*=}
  if [ -f $C ]; then if grep -qE "^\s*$k = " $C; then sed -i -E "s/^(\s*)$k = .*/\1$k = $v/" $C; else sed -i "s/^\[server\]/[server]\n\t$k = $v/" $C; fi; fi
done
rm -f $G/fm.log
echo "load at start: $(cat /proc/loadavg)"
T0=$(date +%s)
export EXTRA_JVM="-Dfm.on=true -Dfm.tag=$TAG $EXTRA_PROPS"
# GATE=1 (default): a run whose log shows "DhGroundClientHooks.tiles failed" or an Exception (but the sound's OpenAL one) is
# stopped at once, the first such line in <out>/gate.txt and on this script's output (coordinator 11-24)
: > $OUT/out.txt; rm -f $OUT/gate.txt
if [ "${GATE:-1}" = 1 ]; then
  # (the check itself every 2 s: a pipe's head ends only when the next line comes, 11-24 hacc49_off hung disconnected)
  ( while sleep 2; do l=$(grep -E 'DhGroundClientHooks\.tiles failed|Exception' $OUT/out.txt 2>/dev/null | grep -v -E 'OpenAL|LIVEWATCH off|Error loading class: |lost connection: Internal Exception: java.nio.channels.ClosedChannelException' | head -1); if [ -n "$l" ]; then echo "$l" > $OUT/gate.txt; pkill -9 -f "Dfm.tag=$TAG( |$)"; break; fi; done ) &
  GW=$!
fi
(cd $G && LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe timeout ${RUN_TIMEOUT:-900} xvfb-run -a -s "-screen 0 1280x720x24" bash ${LAUNCH:-$B/launch-dh.sh} > $OUT/out.txt 2>&1)
RC=$?
[ -n "$GW" ] && kill $GW 2>/dev/null
[ -s $OUT/gate.txt ] && echo "GATE stopped: $(cut -c1-300 $OUT/gate.txt)"
echo "run $TAG exit $RC after $(( $(date +%s) - T0 )) s"
pkill -9 -f "Dfm.tag=$TAG( |$)" 2>/dev/null; sleep 2
cp $G/fm.log $G/logs/latest.log $OUT/ 2>/dev/null; cp $G/screenshots/*.png $OUT/ 2>/dev/null; cp $C $OUT/ 2>/dev/null
ls $OUT/*.png 2>/dev/null | wc -l
python3 $(dirname "$0")/darkcheck.py $OUT 2>/dev/null
