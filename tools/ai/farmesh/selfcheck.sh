#!/bin/bash
# FAR-MESH bench self-check, one command: selfcheck.sh <source tree> <tag> [jar]
# Builds the bench mod from the tree (build.sh; or takes the given jar), then two single-player runs (run.sh, DH loaded):
#  <tag>_sc: -Dfm.selfcheck=true, clouds off: h400 level/45 down + still frames (flicker), h150 level/close, 10 above ground,
#            straight down/up, under water, Nether, End (FmTest SELFCHECK);
#  <tag>_mo: debug 3 motion, h400 and terrain-following h100 at 250 then 400 b/s, one session (red, void, black, status
#            figures, front 1 km, MSPT). Env passes on to run.sh (PREFETCH=true|false, ...).
# PACKCHECK=1 adds a run with a shader pack (stills, GUI, GL errors, shadow-pass skips: the "with the pack" table).
# Then one table (selfcheck.py) to stdout and to /root/bench/fm/<tag>_selfcheck.txt. Each run waits for a quiet machine
# (QUIET, default the dh_ground offline-test waiter) first. Runs take some 3 + 5 minutes on the container.
set -e
D=$(cd "$(dirname "$0")" && pwd); W=$1; TAG=$2; JAR=${3:-/root/bench/fm-$TAG.jar}
[ -n "$3" ] || FMBUILD=/root/bench/fmbuild-$TAG $D/build.sh $W $JAR | tail -1
# a private copy of run.sh: bash reads a script as it runs, so an edit to run.sh during a run would break it
R=$(mktemp /tmp/fm-run-XXXX.sh); cp $D/run.sh $R; cp $D/darkcheck.py $(dirname $R)/darkcheck.py
Q=${QUIET:-/home/user/radaraddon/tools/ai/dhground_p2/quiet.sh}
[ -x "$Q" ] && $Q >/dev/null
MESH=false CLOUDS=false RUN_TIMEOUT=600 EXTRA_PROPS="-Dfm.selfcheck=true -Dfm.full=1.0 -Dfm.wait=90" bash $R ${TAG}_sc $JAR | grep "^run "
[ -x "$Q" ] && $Q >/dev/null
RUN_TIMEOUT=900 EXTRA_PROPS="-Dfm.heights=400,-100 -Dfm.motion=true -Dfm.full=1.0 -Dfm.rounds=2 -Dfm.speeds=250,400 -Dfm.debug=3" bash $R ${TAG}_mo $JAR | grep "^run "
# PACKCHECK=1: a third run with a shader pack (Oculus + BSL, meshWithShaders=after, MESA_DEBUG=1), the stills subset (-Dfm.scplan=pack)
P3=
if [ -n "$PACKCHECK" ]; then
  [ -x "$Q" ] && $Q >/dev/null
  MESA_DEBUG=1 MESH=true PACK=on CFG='meshWithShaders="after"' RUN_TIMEOUT=600 EXTRA_PROPS="-Dfm.selfcheck=true -Dfm.scplan=pack -Dfm.full=1.0 -Dfm.wait=90" bash $R ${TAG}_pk $JAR | grep "^run "
  P3=/root/bench/fm/${TAG}_pk
fi
rm -f $R
python3 $D/selfcheck.py /root/bench/fm/${TAG}_sc /root/bench/fm/${TAG}_mo $P3 | tee /root/bench/fm/${TAG}_selfcheck.txt
