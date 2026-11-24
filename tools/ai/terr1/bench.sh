#!/bin/bash
# TERR-1 offline bench: compile the repo's zone code (optionally mutated) + Terr1Bench, run one mode.
# Usage: W=<work dir with dl/mapped-at.jar and dl/sx/META-INF/libraries> bash bench.sh <tag> [mutation] -- <bench args>
#   mutation: none | nofast (no untouched return outside) | deep (DEEP = -1.2) | noero (erosion unchanged) ; centre-table
#   mutation is -Dterr1.mut=center passed in JAVA_OPTS.
set -e
R=$(cd "$(dirname "$0")/../../.." && pwd); TAG=$1; MUT=$2; shift 2; [ "$1" = -- ] && shift
O=$W/bench-$TAG; rm -rf $O && mkdir -p $O/src $O/cls
cp $R/src/main/java/com/yourname/radaraddon/worldgen/zone/{ZoneDistanceTable,ZoneFieldConstants,ZoneFieldFunction,ZoneTerrain,ZoneBlendFunction,ZoneGateFunction,ZoneGatingVisitor}.java $O/src/
cp $R/src/main/java/com/yourname/radaraddon/campaign/CampaignSingleZone.java $O/src/
case "$MUT" in
  nofast) sed -i 's/if (d >= ZoneFieldConstants.OUTER) return v;/\/\/ MUT/; s/if (d < ZoneFieldConstants.OUTER) values\[i\]/values[i]/; s/if (t == null || n == 0) return;/if (t == null || n == 0) return; if (true) { for (int i = 0; i < n; i++) { FunctionContext c = provider.forIndex(i); values[i] = apply(values[i], t.distance(c.blockX(), c.blockZ())); } return; }/' $O/src/ZoneFieldFunction.java
          # outside the band the formulas then run with d >= OUTER: continents -> DEEP + (v - DEEP) * 1 (exact return at RAMP_OUT dropped too)
          sed -i 's/if (d >= RAMP_OUT) return v;/\/\/ MUT/' $O/src/ZoneFieldConstants.java
          grep -c MUT $O/src/ZoneFieldFunction.java $O/src/ZoneFieldConstants.java ;;
  lift0)  sed -i "s/LIFT = 0.04;/LIFT = 0.0;/" $O/src/ZoneFieldConstants.java; grep -c "LIFT = 0.0;" $O/src/ZoneFieldConstants.java ;;
  deep)   sed -i 's/DEEP = -0.7;/DEEP = -1.2;/' $O/src/ZoneFieldConstants.java; grep -c 'DEEP = -1.2' $O/src/ZoneFieldConstants.java ;;
  noero)  sed -i 's/if (d >= -CORE) return v;/if (true) return v;/' $O/src/ZoneFieldConstants.java; grep -c 'if (true) return v' $O/src/ZoneFieldConstants.java ;;
esac
# constant tuning: TUNE="LAND_MIN=0.3 ERO_MIN=0.1" rewrites those constants in the copied ZoneFieldConstants
for kv in $TUNE; do k=${kv%%=*}; v=${kv#*=}; sed -i -E "s/\b$k = -?[0-9.]+/$k = $v/" $O/src/ZoneFieldConstants.java; grep -o "$k = [-0-9.]*" $O/src/ZoneFieldConstants.java; done
CP=$W/dl/mapped-at.jar:$(find $W/dl/sx/META-INF/libraries -name "*.jar" | tr '\n' ':')
JAVA_TOOL_OPTIONS= javac -nowarn -encoding UTF-8 -proc:none -cp "$CP" -d $O/cls $O/src/*.java $R/tools/ai/terr1/Terr1Bench.java 2>&1 | grep -v "^Note:\|Picked up" || true
JAVA_TOOL_OPTIONS= java -Xmx8g $JAVA_OPTS -cp "$O/cls:$CP" Terr1Bench "$@" 2>&1 | grep -v "Picked up" | tee $O/out.txt | grep -v "^\[" 
