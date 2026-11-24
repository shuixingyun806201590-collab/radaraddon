#!/bin/bash
# FAR-MESH server bench in a dedicated server (needs /root/mcdev from TK-017's recipe: compile_dhground.sh, mkmod.sh,
# runserver.sh). Usage: srvbench.sh <repo> <tile sequence file (FlowSim dump=)> [out dir]; env FMB_PROPS (-Dfmb.* more).
set -e
R=${1:?repo}; SEQ=$(realpath ${2:?sequence}); OUT=$(realpath -m ${3:-/root/mcdev/fmb}); M=/root/mcdev; D=$(cd "$(dirname "$0")" && pwd)
mkdir -p $OUT; rm -rf $OUT/classes $OUT/src; mkdir -p $OUT/src/com/yourname/radaraddon/dhground
bash $M/compile_dhground.sh $OUT/classes $R | tail -1
# (E2E_ONLY=1: the end-to-end flight alone, which compiles against the tree before this branch too)
[ "${E2E_ONLY:-0}" = 1 ] || cp $D/FmSrvBench.java.txt $OUT/src/com/yourname/radaraddon/dhground/FmSrvBench.java
cp $D/FmE2e.java.txt $OUT/src/com/yourname/radaraddon/dhground/FmE2e.java
[ "${E2E_ONLY:-0}" = 1 ] || cp $D/FmFm22.java.txt $OUT/src/com/yourname/radaraddon/dhground/FmFm22.java
cp $D/FmBenchMod.java.txt $OUT/src/com/yourname/radaraddon/dhground/FmBenchMod.java
export JAVA_TOOL_OPTIONS=
javac -nowarn -encoding UTF-8 --release 17 -proc:none -cp "$(cat $M/cp.txt):$OUT/classes" -d $OUT/classes $OUT/src/com/yourname/radaraddon/dhground/*.java 2>&1 | grep -v "^Note:"
# (a bench that does not compile is not run: the server would only wait for its timeout)
[ -f $OUT/classes/com/yourname/radaraddon/dhground/FmE2e.class ] || { echo "BENCH DID NOT COMPILE"; exit 1; }
bash $M/mkmod.sh $OUT/classes radaraddon $OUT/fmb.jar
# (the mod's defaults each run: no config file left from before; SCFG="key=value ..." then set in its [server] part)
rm -f $M/server/config/radaraddon-dhground.toml
if [ -n "$SCFG" ]; then mkdir -p $M/server/config; printf '[server]\n' > $M/server/config/radaraddon-dhground.toml; for kv in $SCFG; do printf '\t%s = %s\n' "${kv%%=*}" "${kv#*=}" >> $M/server/config/radaraddon-dhground.toml; done; fi
# (the bench's properties into the server's JVM arguments for this run, the file put back after)
A=$M/server/user_jvm_args.txt; cp $A $A.bak
printf "\n-Dfmb.seq=%s -Dfmb.out=%s %s\n" "$SEQ" "$OUT/fmb.txt" "$FMB_PROPS" >> $A
TAIL=5 ${SERVER_PREFIX} bash $M/runserver.sh $OUT/fmb.jar ${FMB_TIMEOUT:-3000} > $OUT/tail.txt 2>&1 || true
mv $A.bak $A
cp $M/server/run.out $OUT/run.txt
grep "FMB\|Exception" $OUT/run.txt | sed 's/^.*FMB/FMB/' | head -40
