#!/bin/bash
# Full-machine bench: user's modpack (136 mods incl. early-warning) on Forge 1.20.1-47.3.32, software GL (llvmpipe) under Xvfb.
# Usage: launch.sh [setup|start|stop]      (default: start = setup + run in background)
# env:  RADAR_JAR=/path/to/radaraddon.jar   swap the radaraddon jar (default: pack's jar/early-warning-0.1.6.8.jar)
#       XMX=6G  DISP=:77  LP_THREADS=3  WORLD=<save name for --quickPlaySingleplayer>  RESET=1 (rebuild mods/config from the pack)
# Locale: LC_ALL=C.UTF-8 is required (mods with Chinese file names, e.g. ferritecore, are otherwise unreadable -> ModernFix FakeStateMap crash).
# Memory: 5G heap thrashes (GC ~98%) once DH has generated a while; 6G works. Run nothing else big at the same time.
# Logs: game/logs/latest.log, game/out.txt (stdout); screenshots: tools/xdrive.py shot <png> or F2 -> game/screenshots/.
F=/root/fullbench; C=$F/client; G=$F/game; P=$F/pack
XMX=${XMX:-6G}; DISP=${DISP:-:77}; RADAR_JAR=${RADAR_JAR:-$P/jar/early-warning-0.1.6.8.jar}
NAME=1.20.1-forge-47.3.32

setup() {
  mkdir -p $G
  if [ "${RESET:-0}" = 1 ] || [ ! -d $G/mods ]; then
    rm -rf $G/mods; mkdir -p $G/mods
    for j in $P/mods/*.jar; do ln "$j" "$G/mods/$(basename "$j")"; done   # hard links: no extra disk, the pack copy stays untouched
    mkdir -p $G/config; cp -f $P/config/* $G/config/
    mkdir -p $G/kubejs; cp -rf $P/datapacks/kubejs/data $G/kubejs/
  fi
  rm -f $G/mods/early-warning*.jar $G/mods/radaraddon*.jar
  cp "$RADAR_JAR" $G/mods/early-warning-bench.jar
  # bench B: extra bench-only mods (e.g. the stagemark probe), space separated
  rm -f $G/mods/zz-bench-*.jar
  for x in ${EXTRA_MODS:-}; do cp "$x" "$G/mods/zz-bench-$(basename "$x")"; done
  # boot fix (not a user value; the pack has no canary.properties): Canary's chunk.replace_streams @Redirect collides with
  # C2ME's MixinChunkTicketManager on DistanceManager -> 'Critical injection failure' when a world loads.
  mkdir -p $G/config; grep -q '^mixin.chunk.replace_streams=false' $G/config/canary.properties 2>/dev/null || echo 'mixin.chunk.replace_streams=false' >> $G/config/canary.properties
  # client-only options for a headless box (no user config is touched)
  python3 - "$G/options.txt" <<'PY'
import sys, os
p = sys.argv[1]
want = {'renderDistance': '10', 'simulationDistance': '5', 'maxFps': '30', 'pauseOnLostFocus': 'false', 'soundCategory_master': '0.0',
        'onboardAccessibility': 'false', 'tutorialStep': 'none', 'skipMultiplayerWarning': 'true', 'joinedFirstServer': 'true', 'guiScale': '2'}
lines = open(p).read().splitlines() if os.path.exists(p) else []
seen = set()
for i, l in enumerate(lines):
    k = l.split(':', 1)[0]
    if k in want: lines[i] = k + ':' + want[k]; seen.add(k)
lines += [k + ':' + v for k, v in want.items() if k not in seen]
open(p, 'w').write('\n'.join(lines) + '\n')
PY
}

cmdline() {
  python3 - "$C" "$NAME" "$G" "$XMX" "${WORLD:-}" <<'PY'
import json, os, sys, shlex
root, name, game, xmx, world = sys.argv[1:6]
lib = os.path.join(root, 'libraries')
f = json.load(open(f'{root}/versions/{name}/{name}.json')); v = json.load(open(f'{root}/versions/1.20.1/1.20.1.json'))
def ok(l):
    r = l.get('rules')
    if not r: return True
    a = False
    for x in r:
        o = x.get('os', {}).get('name')
        if o is None or o == 'linux': a = x['action'] == 'allow'
    return a
cp = []
for l in f['libraries'] + v['libraries']:
    if not ok(l): continue
    art = l.get('downloads', {}).get('artifact')
    if art:
        p = os.path.join(lib, art['path'])
        if p not in cp: cp.append(p)
cp.append(f'{root}/versions/{name}/{name}.jar')
sub = {'${library_directory}': lib, '${classpath_separator}': ':', '${version_name}': name}
def s(x):
    for k, val in sub.items(): x = x.replace(k, val)
    return x
args = ['/usr/lib/jvm/java-17-openjdk-amd64/bin/java', '-Xmx' + xmx, '-XX:+UseG1GC'] + os.environ.get('EXTRA_JVM', '').split() + [s(a) for a in f['arguments']['jvm']] + \
    ['-cp', ':'.join(cp), f['mainClass'], '--username', 'Tester', '--version', name, '--gameDir', game,
     '--assetsDir', '/root/bench/client/assets', '--assetIndex', v['assetIndex']['id'], '--uuid', '00000000000000000000000000000001',
     '--accessToken', '0', '--userType', 'legacy', '--versionType', 'release', '--width', '1280', '--height', '720'] + \
    (['--quickPlaySingleplayer', world] if world else []) + f['arguments']['game']
print(' '.join(shlex.quote(a) for a in args))
PY
}

case "${1:-start}" in
  setup) setup ;;
  stop) pkill -f "gameDir $G" ; sleep 3; pkill -9 -f "gameDir $G"; pkill -f "Xvfb $DISP" ;;
  cmd) cmdline ;;
  start)
    if pgrep -af 'fm.tag=99-stage8' >/dev/null; then echo "stage8 bench job running; wait"; exit 3; fi
    setup
    pgrep -f "Xvfb $DISP" >/dev/null || { Xvfb $DISP -screen 0 1280x720x24 -nolisten tcp >/dev/null 2>&1 & sleep 2; }
    cd $G
    export LANG=C.UTF-8 LC_ALL=C.UTF-8 DISPLAY=$DISP LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe LP_NUM_THREADS=${LP_THREADS:-3} JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
    # bench B: TRACE=<file.trace> runs the client under apitrace (whole session)
    if [ -n "${TRACE:-}" ]; then nohup bash -c "apitrace trace --api gl -o $TRACE $(cmdline)" > $G/out.txt 2>&1 &
    else nohup bash -c "$(cmdline)" > $G/out.txt 2>&1 &
    fi
    echo "started pid $! (DISPLAY=$DISP); log: $G/logs/latest.log" ;;
esac
